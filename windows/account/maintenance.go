package main

import (
 "crypto/sha256"
 "encoding/json"
 "fmt"
 "io"
 "net/http"
 "os"
 "path/filepath"
 "regexp"
 "strconv"
 "strings"
 "time"
)

// Public downloads never receive the user's account credentials.
var installedTag = "v0.12.0-rc.44"
const repo = "sivasaiboggu/SkyGlide"
const developmentName = "SkyGlide-Setup-x64-development-signed.exe"
const previewName = "SkyGlide-Setup-x64-unsigned.exe"
var releasePattern = regexp.MustCompile(`^v(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})(?:-rc\.([1-9][0-9]{0,5}))?$`)

func newer(tag, current string) bool {
 a,b := releasePattern.FindStringSubmatch(tag),releasePattern.FindStringSubmatch(current)
 if a==nil||b==nil{return false}
 for i:=1;i<=4;i++ {
  if a[i]==b[i]{continue}
  if i==4 && (a[i]==""||b[i]==""){return a[i]==""}
  x,_:=strconv.Atoi(a[i]); y,_:=strconv.Atoi(b[i])
  return x>y
 }
 return false
}

type releaseAsset struct {Name,Digest,State string}
type publishedRelease struct {
 Tag string `json:"tag_name"`
 Draft bool
 Prerelease bool
 Assets []releaseAsset
}
type updateResult struct {Tag, Notice string; Ready bool}

func latest(entries []publishedRelease)(string,releaseAsset){
 var asset releaseAsset
 best:=""
 for _,r:=range entries{
  if r.Draft||!newer(r.Tag,installedTag)||(best!=""&&!newer(r.Tag,best)){continue}
  priority:=0
  seen:=map[string]bool{}
  ambiguous:=false
  for _,a:=range r.Assets{
   if seen[a.Name]{ambiguous=true;break}
   seen[a.Name]=true
  }
  if ambiguous{continue}
  for _,a:=range r.Assets{
   if !eligible(r.Tag,r.Prerelease,a){continue}
   rank:=map[string]int{previewName:1,developmentName:2,"SkyGlide-Setup-x64.exe":3}[a.Name]
   if a.State=="uploaded"&&rank>priority{
    best,asset,priority=r.Tag,a,rank
   }
  }
 }
 return best,asset
}

// Do not follow an asset redirect to arbitrary origins. No credentialed
// client is used, even for a public release under the same GitHub account.
func publicRedirect(req *http.Request,via []*http.Request)error{
 if len(via)>6||req.URL.Scheme!="https"||req.URL.User!=nil{return invalid}
 switch strings.ToLower(req.URL.Host){
 case "github.com","api.github.com","release-assets.githubusercontent.com","objects.githubusercontent.com":return nil
 }
 return invalid
}
func fetchPublic(url string, timeout time.Duration)(io.ReadCloser,error){
 c:=http.Client{Timeout:timeout,CheckRedirect:publicRedirect}
 res,err:=c.Get(url)
 if err!=nil{return nil,err}
 if res.StatusCode!=200{res.Body.Close();return nil,invalid}
 return res.Body,nil
}

func matches(path,digest string,limit int64)bool{
 f,err:=os.Open(path);if err!=nil{return false};defer f.Close()
 h:=sha256.New()
 n,err:=io.Copy(h,io.LimitReader(f,limit+1))
 return err==nil&&n>0&&n<=limit&&fmt.Sprintf("%x",h.Sum(nil))==digest
}
func download(url,folder,name,digest string,limit int64, trust func(string)bool)error{
 if !regexp.MustCompile("^[0-9a-f]{64}$").MatchString(digest){return invalid}
 root,err:=os.UserCacheDir();if err!=nil{return err}
 dir:=filepath.Join(root,"SkyGlide",folder)
 if err=os.MkdirAll(dir,0700);err!=nil{return err}
 target:=filepath.Join(dir,name)
 if matches(target,digest,limit){
  if !trust(target){return invalid}
  return nil
 }
 body,err:=fetchPublic(url,180*time.Second);if err!=nil{return err};defer body.Close()
 // Keep the original extension for Authenticode. Promote only verified
 // files to a discoverable installer name, never an untrusted download.
 stage,err:=os.MkdirTemp(dir,".pending-");if err!=nil{return err}
 defer os.RemoveAll(stage)
 f,err:=os.OpenFile(filepath.Join(stage,name),os.O_WRONLY|os.O_CREATE|os.O_EXCL,0600);if err!=nil{return err}
 n,err:=io.Copy(f,io.LimitReader(body,limit+1))
 if f.Close()!=nil||err!=nil||n>limit||!matches(f.Name(),digest,limit)||!trust(f.Name()){return invalid}
 return os.Rename(f.Name(),target)
}
func maintain(action string)updateResult{
 failure:=updateResult{Notice:"Update check unavailable. Try again later."}
 body,err:=fetchPublic("https://api.github.com/repos/"+repo+"/releases?per_page=15",12*time.Second)
 if err!=nil{return failure}
 defer body.Close()
 var releases []publishedRelease
 if json.NewDecoder(io.LimitReader(body,2<<20)).Decode(&releases)!=nil||len(releases)==0{return failure}
 tag,a:=latest(releases)
 result:=updateResult{Tag:tag}
 if tag!=""&&action=="stageUpdate"{
  url:="https://github.com/"+repo+"/releases/download/"+tag+"/"+a.Name
  result.Ready=strings.HasPrefix(a.Digest,"sha256:")&&download(url,"Updates",tag+"-"+a.Name,strings.TrimPrefix(a.Digest,"sha256:"),100<<20,func(path string)bool{return trustedStage(path,tag,a)})==nil
  if !result.Ready{result.Notice="Download failed verification. See the release on GitHub."}
 }
 return result
}
