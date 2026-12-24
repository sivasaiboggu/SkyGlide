package main

import (
 "bufio"
 "crypto/rand"
 "crypto/subtle"
 "fmt"
 "io"
 "net"
 "net/http"
 "regexp"
 "strings"
 "sync"
 "time"
)

// A single foreground client. One pending request at a time, no retries of
// side effects. No filesystem paths, command lines, screen or audio payloads.
var pcNames=regexp.MustCompile("^(calculator|notepad|paint)$")
type linkState struct{
 sync.Mutex
 active,claimed,delivered,ready bool
 deadline time.Time
 seq int
 request,receipt string
 output io.Writer
}
func (s *linkState)emit(msg string){fmt.Fprintln(s.output,msg)}
func (s *linkState)finish(status string){
 if strings.HasPrefix(s.request,"pc|"){s.receipt=fmt.Sprintf("%d|%s",s.seq,status)
 }else if s.request!="" {s.emit("result|"+status)}
 s.request="";s.delivered=false;s.ready=false
}
func (s *linkState)expire(){
 if s.request!=""&&time.Now().After(s.deadline){s.finish("expired")}
}
func (s *linkState)start(direction,name string){
 s.seq++;s.request=direction+"|"+fmt.Sprint(s.seq)+"|"+name
 s.deadline=time.Now().Add(35*time.Second)
}
func (s *linkState)console(line string){
 s.Lock();defer s.Unlock();s.expire()
 if line=="accept"&&s.claimed&&!s.active{s.active=true;s.emit("linked");return}
 if !s.active{return}
 if line=="cancel"{s.finish("cancel");return}
 action,value,ok:=strings.Cut(line,"|")
 if !ok{return}
 if action=="phone"&&appTitle.MatchString(value){
  if s.request!=""{s.emit("result|busy");return}
  s.start(action,value)
 }else if strings.HasPrefix(s.request,"pc|")&&value==fmt.Sprint(s.seq){
  switch action {
  case "allow":
   if !s.ready{s.ready=true;s.emit("launch|"+strings.TrimPrefix(s.request,"pc|"))}
  case "cancel": s.finish("cancel")
  case "verified","unknown": if s.ready{s.finish(action)}
  }
 }
}

func pairedServer(listener net.Listener,server *http.Server,input io.Reader,output io.Writer,limit time.Duration,pin,invite string)(string,error){
 var key [27]byte
 if _,err:=rand.Read(key[:]);err!=nil{return "",err}
 token:=codec.EncodeToString(key[3:])
 check:=fmt.Sprintf("%06d",(int(key[0])<<16|int(key[1])<<8|int(key[2]))%1000000)
 state:=&linkState{output:output}
 end:=make(chan struct{},1)
 stop:=func(){select{case end<-struct{}{}:default:}}
 start:=time.Now()
 server.Handler=http.HandlerFunc(func(w http.ResponseWriter,r *http.Request){
  w.Header().Set("Cache-Control","no-store")
  w.Header().Set("Content-Type","text/plain")
  path:=r.URL.Path
  credential:=token
  if path=="/join"{credential=invite}
  if r.Method!="POST"||len(path)>96||subtle.ConstantTimeCompare([]byte(r.Header.Get("Authorization")),[]byte("Bearer "+credential))!=1{
   w.WriteHeader(403);return
  }
  state.Lock();defer state.Unlock()
  if time.Since(start)>=limit{w.WriteHeader(410);return}
  if path=="/join"{
   if state.claimed||time.Since(start)>=90*time.Second{w.WriteHeader(409);return}
   state.claimed=true
   state.emit("confirm|"+check)
   fmt.Fprint(w,token+"|"+check);return
  }
  if !state.claimed{w.WriteHeader(403);return}
  if path=="/leave"{
   w.WriteHeader(204);if f,ok:=w.(http.Flusher);ok{f.Flush()};stop();return
  }
  if !state.active{fmt.Fprint(w,"waiting");return}
  state.expire()
  switch {
  case path=="/poll":
   if strings.HasPrefix(state.request,"phone|")&&!state.delivered{
    state.delivered=true;fmt.Fprint(w,state.request);return
   }
   if state.receipt!=""{fmt.Fprint(w,"result|"+state.receipt);return}
   fmt.Fprint(w,"linked")
  case strings.HasPrefix(path,"/pc/"):
   name:=strings.TrimPrefix(path,"/pc/")
   if state.request!=""||!pcNames.MatchString(name){w.WriteHeader(409);return}
   state.receipt=""
   state.start("pc",name);state.emit(state.request);fmt.Fprint(w,state.seq)
  case strings.HasPrefix(path,"/cancel/")&&path=="/cancel/"+fmt.Sprint(state.seq)&&state.request!="":
   state.finish("cancel");w.WriteHeader(204)
  case strings.HasPrefix(state.request,"phone|")&&state.delivered:
   id:="/"+fmt.Sprint(state.seq)
   switch {
   case path=="/ready"+id&&!state.ready:state.ready=true
   case path=="/verified"+id&&state.ready:state.finish("verified")
   case path=="/unknown"+id:state.finish("unknown")
   default:w.WriteHeader(409);return
   }
   w.WriteHeader(204)
  default:w.WriteHeader(409)
  }
 })
 defer server.Close()
 if _,err:=fmt.Fprintf(output,"SG2|%s|%s|%s\n",listener.Addr(),pin,invite);err!=nil{return "",err}
 go func(){
  scanner:=bufio.NewScanner(input)
  scanner.Buffer(make([]byte,128),256)
  for scanner.Scan(){state.console(scanner.Text())}
  stop()
 }()
 go func(){server.Serve(listener);stop()}()
 ticker:=time.NewTicker(time.Second);defer ticker.Stop()
 for {
  select{
  case <-end:return "closed",nil
  case <-ticker.C:
   state.Lock();state.expire();expired:=time.Since(start)>=limit||(!state.active&&time.Since(start)>=90*time.Second);state.Unlock()
   if expired{return "expired",nil}
  }
 }
}
