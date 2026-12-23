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

func TestPhoneSingleUse(t *testing.T){
 r,w:=io.Pipe()
 defer r.Close()
 done:=make(chan string,1)
 go func(){s,_:=phoneExchange(net.IPv4(127,0,0,1),"Spotify",w,5*time.Second);w.Close();done<-s}()
 line,err:=bufio.NewReader(r).ReadString('\n')
 if err!=nil{t.Fatal(err)}
 p:=strings.Split(strings.TrimSpace(line),"|")
 if len(p)!=4||p[0]!="SG1"{t.Fatal("missing QR")}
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
 defer client.CloseIdleConnections()
 post:=func(path,token string,code int)string{
  req,_:=http.NewRequest("POST","https://"+p[1]+path,nil)
  req.Header.Set("Authorization","Bearer "+token)
  res,err:=client.Do(req);if err!=nil{t.Fatal(err)}
  defer res.Body.Close()
  if res.StatusCode!=code{t.Fatalf("unexpected status %d",res.StatusCode)}
  b,_:=io.ReadAll(res.Body);return string(b)
 }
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
func TestPhoneRejectNonNames(t *testing.T){
 for _,bad:=range []string{"","../settings","https://x","A\nB","cmd;calc"}{
 if appTitle.MatchString(bad){t.Error("not an app name")}
 }
}