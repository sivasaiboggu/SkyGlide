package main

import(
 "bufio"
 "crypto/sha256"
 "crypto/tls"
 "crypto/x509"
 "fmt"
 "io"
 "net"
 "net/http"
 "strings"
 "testing"
 "time"
)

func pinnedPost(t *testing.T,p []string)func(string,string,int)string{
 t.Helper()
 // Pin the exact self-signed leaf carried by this test's QR.
 conn,err:=tls.Dial("tcp",p[1],&tls.Config{InsecureSkipVerify:true,VerifyConnection:func(cs tls.ConnectionState)error{
  h:=sha256.Sum256(cs.PeerCertificates[0].Raw)
  if codec.EncodeToString(h[:])!=p[2]{return fmt.Errorf("wrong certificate")}
  return cs.PeerCertificates[0].VerifyHostname("127.0.0.1")
 }})
 if err!=nil{t.Fatal(err)}
 pool:=x509.NewCertPool()
 pool.AddCert(conn.ConnectionState().PeerCertificates[0]);conn.Close()
 client:=&http.Client{Timeout:time.Second,Transport:&http.Transport{TLSClientConfig:&tls.Config{RootCAs:pool}}}
 t.Cleanup(client.CloseIdleConnections)
 return func(path,token string,code int)string{
  req,_:=http.NewRequest("POST","https://"+p[1]+path,nil)
  req.Header.Set("Authorization","Bearer "+token)
  res,err:=client.Do(req);if err!=nil{t.Fatal(err)}
  defer res.Body.Close()
  if res.StatusCode!=code{t.Fatalf("unexpected status %d",res.StatusCode)}
  b,_:=io.ReadAll(res.Body);return string(b)
 }
}

func TestPhoneSingleUse(t *testing.T){
 r,w:=io.Pipe()
 defer r.Close()
 done:=make(chan string,1)
 go func(){s,_:=phoneExchange(net.IPv4(127,0,0,1),"Spotify",w,5*time.Second);w.Close();done<-s}()
 line,err:=bufio.NewReader(r).ReadString('\n')
 if err!=nil{t.Fatal(err)}
 p:=strings.Split(strings.TrimSpace(line),"|")
 if len(p)!=4||p[0]!="SG1"{t.Fatal("missing QR")}
 post:=pinnedPost(t,p)
 post("/request","wrong",403)
 post("/verified",p[3],409)
 if post("/request",p[3],200)!="Spotify"{t.Fatal("unexpected name")}
 post("/request",p[3],409)
 post("/verified",p[3],409)
 post("/ready",p[3],204)
 post("/ready",p[3],409)
 post("/verified",p[3],204)
 if <-done!="verified"{t.Fatal("missing receipt")}
}
func TestTwoWayPair(t *testing.T){
 r,w:=io.Pipe()
 input,cmd:=io.Pipe()
 defer cmd.Close()
 defer r.Close()
 events:=make(chan string,16)
 go func(){
  lines:=bufio.NewScanner(r)
  for lines.Scan(){events<-lines.Text()}
  close(events)
 }()
 done:=make(chan string,1)
 go func(){
  status,_:=phoneServer(net.IPv4(127,0,0,1),"",w,10*time.Second,input)
  w.Close()
  done<-status
 }()
 read:=func()string{
  select{
  case s:=<-events:return s
  case <-time.After(2*time.Second):t.Fatal("missing PC event");return ""
  }
 }
 p:=strings.Split(read(),"|")
 if len(p)!=4||p[0]!="SG2"{t.Fatal("missing QR")}
 post:=pinnedPost(t,p)
 post("/join","bad",403)
 join:=strings.Split(post("/join",p[3],200),"|")
 if len(join)!=2||len(join[0])!=32||read()!="confirm|"+join[1]{t.Fatal("comparison mismatch")}
 key:=join[0]
 post("/join",p[3],409)
 post("/poll",p[3],403)
 if post("/pc/calculator",key,200)!="waiting"{t.Fatal("approval bypass")}
 fmt.Fprintln(cmd,"accept")
 if read()!="linked"{t.Fatal("missing paired state")}
 post("/pc/cmd",key,409)
 post("/pc/notepad.exe",key,409)
 if post("/pc/notepad",key,200)!="1"||read()!="pc|1|notepad"{t.Fatal("PC request")}
 fmt.Fprintln(cmd,"allow|0")
 fmt.Fprintln(cmd,"verified|1")
 fmt.Fprintln(cmd,"allow|1")
 if read()!="launch|1|notepad"{t.Fatal("unexpected launch")}
 fmt.Fprintln(cmd,"verified|1")
 fmt.Fprintln(cmd,"phone|Spotify")
 // A following input line is only read after the previous console turn.
 fmt.Fprintln(cmd,"noop")
 if post("/poll",key,200)!="phone|2|Spotify"{t.Fatal("phone request")}
 if post("/poll",key,200)!="result|1|verified"{t.Fatal("PC verification missing")}
 post("/verified/2",key,409)
 post("/ready/1",key,409)
 post("/ready/2",key,204)
 post("/ready/2",key,409)
 post("/verified/2",key,204)
 if read()!="result|verified"{t.Fatal("phone receipt")}
 post("/verified/2",key,409)
 post("/pc/paint",key,200)
 if read()!="pc|3|paint"{t.Fatal("second launch")}
 post("/cancel/3",key,204)
 fmt.Fprintln(cmd,"allow|3")
 if post("/poll",key,200)!="result|3|cancel"{t.Fatal("cancelled request replayed")}
 post("/leave",key,204)
 if <-done!="closed"{t.Fatal("disconnect failed")}
 if read()!=""{t.Fatal("stale launch")}
}

// Expire both directions using past deadlines, without real-time sleeps.
func TestPairedDeadlineRejectsLateApprovals(t *testing.T) {
	var events strings.Builder
	s := &linkState{output: &events, active: true, claimed: true}
	s.start("pc", "calculator")
	s.deadline = time.Now().Add(-time.Second)
	s.console("allow|1")
	if events.Len() != 0 || s.receipt != "1|expired" || s.request != "" || s.ready {
		t.Fatal("late PC approval must only produce an expired receipt")
	}
	s.console("phone|Spotify")
	s.delivered, s.ready = true, true
	s.deadline = time.Now().Add(-time.Second)
	s.expire()
	if events.String() != "result|expired\n" || s.delivered || s.ready || s.request != "" {
		t.Fatal("phone request survived expiry")
	}
	events.Reset()
	s.start("pc", "paint")
	s.console("allow|1")
	s.console("allow|3")
	s.console("allow|3")
	if events.String() != "launch|3|paint\n" {
		t.Fatal("stale or repeated approval was accepted")
	}
}

func TestPhoneRejectNonNames(t *testing.T){
 for _,bad:=range []string{"","../settings","https://x","A\nB","cmd;calc"}{
 if appTitle.MatchString(bad){t.Error("not an app name")}
 }
}