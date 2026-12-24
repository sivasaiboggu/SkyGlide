package main

import (
 "crypto/ecdsa"
 "crypto/elliptic"
 "crypto/rand"
 "crypto/sha256"
 "crypto/subtle"
 "crypto/tls"
 "crypto/x509"
 "errors"
 "fmt"
 "io"
 "log"
 "math/big"
 "net"
 "net/http"
 "regexp"
 "sync/atomic"
 "time"
)

// One outbound app name per QR. There is no inbound control or file API.
var appTitle=regexp.MustCompile("^[A-Za-z0-9][A-Za-z0-9 .&+-]{0,47}$")

func privateAddress() net.IP {
 ifaces,_:=net.Interfaces()
 for _,i:=range ifaces {
  if i.Flags&net.FlagUp==0 || i.Flags&net.FlagLoopback!=0 || i.Flags&net.FlagPointToPoint!=0 || len(i.HardwareAddr)==0 {continue}
  addresses,_:=i.Addrs()
  for _,a:=range addresses{
   if n,ok:=a.(*net.IPNet);ok&&n.IP.To4()!=nil&&n.IP.IsPrivate(){return n.IP.To4()}
  }
 }
 return nil
}

func phoneExchange(ip net.IP,app string,output io.Writer,limit time.Duration)(string,error) {
 if !appTitle.MatchString(app){return "",errors.New("invalid destination")}
 return phoneServer(ip,app,output,limit,nil)
}

func phoneServer(ip net.IP,app string,output io.Writer,limit time.Duration,input io.Reader)(string,error){
 if ip==nil{return "",errors.New("invalid destination")}
 key,err:=ecdsa.GenerateKey(elliptic.P256(),rand.Reader)
 if err!=nil{return "",err}
 now:=time.Now()
 template:=&x509.Certificate{SerialNumber:big.NewInt(now.UnixNano()),IPAddresses:[]net.IP{ip},
 NotBefore:now.Add(-time.Minute),NotAfter:now.Add(limit+time.Minute),
 KeyUsage:x509.KeyUsageDigitalSignature,ExtKeyUsage:[]x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth}}
 der,err:=x509.CreateCertificate(rand.Reader,template,template,&key.PublicKey,key)
 if err!=nil{return "",err}
 cert:=tls.Certificate{Certificate:[][]byte{der},PrivateKey:key}
 pin:=sha256.Sum256(der)
 var secret [24]byte
 if _,err=rand.Read(secret[:]);err!=nil{return "",err}
 code:=codec.EncodeToString(secret[:])
 socket,err:=net.ListenTCP("tcp4",&net.TCPAddr{IP:ip})
 if err!=nil{return "",err}
 defer socket.Close()
 listener:=tls.NewListener(socket,&tls.Config{MinVersion:tls.VersionTLS12,Certificates:[]tls.Certificate{cert}})
 var taken,ready atomic.Bool
 result:=make(chan string,1)
 server:=&http.Server{ReadTimeout:4*time.Second,WriteTimeout:4*time.Second,IdleTimeout:5*time.Second,MaxHeaderBytes:2048,ErrorLog:log.New(io.Discard,"",0)}
 if input!=nil{return pairedServer(listener,server,input,output,limit,codec.EncodeToString(pin[:]),code)}
 server.Handler=http.HandlerFunc(func(w http.ResponseWriter,r *http.Request){
  w.Header().Set("Cache-Control","no-store")
  if r.Method!="POST"||subtle.ConstantTimeCompare([]byte(r.Header.Get("Authorization")),[]byte("Bearer "+code))!=1{w.WriteHeader(403);return}
  switch r.URL.Path {
  case "/request":
   if !taken.CompareAndSwap(false,true){w.WriteHeader(409);return}
   w.Header().Set("Content-Type","text/plain")
   io.WriteString(w,app)
  case "/ready":
   if !taken.Load()||!ready.CompareAndSwap(false,true){w.WriteHeader(409);return}
   w.WriteHeader(204)
  case "/verified","/cancel","/unknown":
   if r.URL.Path=="/verified"&&!ready.Load(){w.WriteHeader(409);return}
   if !taken.Load(){w.WriteHeader(409);return}
   w.WriteHeader(204)
   if flush,ok:=w.(http.Flusher);ok{flush.Flush()}
   select{case result<-r.URL.Path[1:]:default:}
  default:w.WriteHeader(404)
  }
 })
 defer server.Close()
 stopped:=make(chan error,1)
 go func(){stopped<-server.Serve(listener)}()
 if _,err=fmt.Fprintf(output,"SG1|%s|%s|%s\n",socket.Addr(),codec.EncodeToString(pin[:]),code);err!=nil{return "",err}
 select{
 case s:=<-result:return s,nil
 case e:=<-stopped:return "",e
 case <-time.After(limit):return "expired",nil
 }
}