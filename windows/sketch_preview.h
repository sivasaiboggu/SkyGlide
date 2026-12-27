// Only decode PNG bytes from the bundled sketch worker. Model output never
// reaches the image decoder directly. The preview shares freehand's lifetime.
namespace Freehand {
bool preview(const string& result){
 const string prefix="{\"ink\": \"";
 if(result.size()<prefix.size()+46||result.compare(0,prefix.size(),prefix)!=0||
    result.compare(result.size()-2,2,"\"}")!=0)return false;
 const char* data=result.data()+prefix.size();
 DWORD len=DWORD(result.size()-prefix.size()-2),bytes=0;
 if(!CryptStringToBinaryA(data,len,CRYPT_STRING_BASE64,nullptr,&bytes,nullptr,nullptr)||
    bytes<33||bytes>200000)return false;
 vector<BYTE> png(bytes);
 if(!CryptStringToBinaryA(data,len,CRYPT_STRING_BASE64,png.data(),&bytes,nullptr,nullptr)||
    bytes<33||memcmp(png.data(),"\x89PNG\r\n\x1a\n\0\0\0\rIHDR",16)!=0)return false;
 auto dimension=[&](int i){return (DWORD(png[i])<<24)|(DWORD(png[i+1])<<16)|(DWORD(png[i+2])<<8)|png[i+3];};
 const DWORD w=dimension(16),h=dimension(20);
 if(!w||!h||w>2048||h>2048)return false;
 Com<IStream> stream;
 ULONG written=0;
 if(FAILED(CreateStreamOnHGlobal(nullptr,TRUE,&stream.p))||
    FAILED(stream.p->Write(png.data(),bytes,&written))||written!=bytes||
    FAILED(stream.p->Seek({},STREAM_SEEK_SET,nullptr)))return false;
 Bitmap source(stream.p,FALSE);
 if(source.GetLastStatus()!=Ok||source.GetWidth()!=w||source.GetHeight()!=h||!create(area))return false;
 bool ok=false;
 {
  Bitmap target(canvas.w,canvas.h,canvas.w*4,PixelFormat32bppPARGB,static_cast<BYTE*>(canvas.bits));
  Graphics g(&target);
  float scale=min(1.f,min(canvas.w*.92f/w,canvas.h*.92f/h));
  int width=int(w*scale),height=int(h*scale);
  g.SetInterpolationMode(InterpolationModeHighQualityBicubic);
  ok=g.DrawImage(&source,(canvas.w-width)/2,(canvas.h-height)/2,width,height)==Ok;
 }
 if(ok&&current()&&canvas.present(bounds.left,bounds.top))return true;
 clear();return false;
}
}
