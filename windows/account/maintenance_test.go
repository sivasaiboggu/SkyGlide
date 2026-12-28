package main

import (
 "os"
 "path/filepath"
 "testing"
 "net/http"
)
func TestReleaseOrder(t *testing.T){
 for tag,want:=range map[string]bool{"v0.12.0-rc.9":false,"v0.12.0-rc.12":false,"v0.12.0-rc.13":true,"v0.12.0":true,"v0.11.0":false,"v1.0.0":true,"v0.12.0-rc.13/../":false}{
  if newer(tag,"v0.12.0-rc.12")!=want{t.Fatal(tag)}
 }
 asset:=[]releaseAsset{{Name:previewName,State:"uploaded"}}
 tag,_:=latest([]publishedRelease{{"v9.0.0",true,false,asset},{"v8.0.0",false,false,nil},{"v7.0.0",false,false,asset},{"v6.0.0",false,false,asset}})
 if tag!="v7.0.0"{t.Fatal(tag)}
}
func TestDownloadValidation(t *testing.T){
 file:=filepath.Join(t.TempDir(),"fixture")
 if err:=os.WriteFile(file,[]byte("abc"),0600);err!=nil{t.Fatal(err)}
 const hash="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
 if !matches(file,hash,3)||matches(file,hash,2)||matches(file,hash[:63]+"0",100){t.Fatal("file verification")}
}

func TestSignedPreviewPreference(t *testing.T){
 assets:=[]releaseAsset{{Name:developmentName,State:"uploaded"},{Name:previewName,State:"uploaded"}}
 _,asset:=latest([]publishedRelease{{"v9.0.0",false,false,assets}})
 if asset.Name!=developmentName{t.Fatal(asset.Name)}
 assets=append(assets,releaseAsset{Name:"SkyGlide-Setup-x64.exe",State:"uploaded"})
 _,asset=latest([]publishedRelease{{"v9.0.0",false,false,assets}})
 if asset.Name!="SkyGlide-Setup-x64.exe"{t.Fatal(asset.Name)}
}

func TestReleaseOriginAndAmbiguity(t *testing.T){
 for url,ok:=range map[string]bool{
  "https://release-assets.githubusercontent.com/file":true,
  "https://objects.githubusercontent.com/file":true,
  "https://github.com.evil.example/file":false,
  "https://github.com@127.0.0.1/file":false,
  "http://github.com/file":false,
  "https://github.com:9988/file":false,
 }{
  req,err:=http.NewRequest("GET",url,nil)
  if err!=nil||(publicRedirect(req,nil)==nil)!=ok{t.Fatal(url)}
 }
 a:=releaseAsset{Name:developmentName,State:"uploaded"}
 if tag,_:=latest([]publishedRelease{{"v9.0.0",false,false,[]releaseAsset{a,a}}});tag!=""{t.Fatal("duplicate installer")}
}

func TestStableChannel(t *testing.T) {
 old:=productionPin
 defer func(){productionPin=old}()
 productionPin="0123456789abcdef0123456789abcdef01234567"
 unsigned:=[]releaseAsset{{Name:previewName,State:"uploaded"}}
 signed:=[]releaseAsset{{Name:stableSetup,State:"uploaded"}}
 releases:=[]publishedRelease{
  {"v6.0.0",false,false,unsigned},
  {"v5.0.0-rc.1",false,false,signed},
  {"v4.0.0",false,true,signed},
  {"v3.0.0",false,false,signed},
 }
 if tag,_:=latest(releases);tag!="v3.0.0"{t.Fatal(tag)}
 productionPin="invalid"
 if tag,_:=latest(releases);tag!=""{t.Fatal("invalid pin accepted")}
}

func TestCacheHitRechecksPublisher(t *testing.T){
 root:=t.TempDir()
 t.Setenv("LOCALAPPDATA",root)
 t.Setenv("XDG_CACHE_HOME",root)
 t.Setenv("HOME",root)
 cache,err:=os.UserCacheDir()
 if err!=nil{t.Fatal(err)}
 dir:=filepath.Join(cache,"SkyGlide","TestUpdates")
 if err=os.MkdirAll(dir,0700);err!=nil{t.Fatal(err)}
 file:=filepath.Join(dir,stableSetup)
 if err=os.WriteFile(file,[]byte("abc"),0600);err!=nil{t.Fatal(err)}
 const hash="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
 for _,approve:=range []bool{false,true}{
  checked:=false
  err:=download("","TestUpdates",stableSetup,hash,3,func(path string)bool{
   checked=path==file
   return approve
  })
  if !checked||(err==nil)!=approve{t.Fatal("cached installer bypassed the publisher decision")}
 }
}
