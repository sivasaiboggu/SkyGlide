// Target crop only. A duplicated monitor remains on the GPU. The staging
// texture is exactly the approved rectangle and never reused across windows.
namespace DesktopFrame {
bool draw(Gdiplus::Graphics& graphics, RECT rect, int width, int height) {
 static HMODULE runtime=LoadLibraryExW(L"d3d11.dll",nullptr,LOAD_LIBRARY_SEARCH_SYSTEM32);
 static auto create=runtime?reinterpret_cast<decltype(&D3D11CreateDevice)>(
   GetProcAddress(runtime,"D3D11CreateDevice")):nullptr;
 if(!create)return false;
 auto monitor=MonitorFromRect(&rect,MONITOR_DEFAULTTONULL);
 if(!monitor)return false;
 Com<ID3D11Device> device;
 Com<ID3D11DeviceContext> context;
 if(FAILED(create(nullptr,D3D_DRIVER_TYPE_HARDWARE,nullptr,D3D11_CREATE_DEVICE_BGRA_SUPPORT,
     nullptr,0,D3D11_SDK_VERSION,&device.p,nullptr,&context.p)))return false;
 Com<IDXGIDevice> dx;
 Com<IDXGIAdapter> adapter;
 if(FAILED(device->QueryInterface(IID_IDXGIDevice,(void**)&dx.p))||
    FAILED(dx->GetAdapter(&adapter.p)))return false;
 for(UINT n=0;;++n){
  Com<IDXGIOutput> output;
  if(FAILED(adapter->EnumOutputs(n,&output.p)))return false;
  DXGI_OUTPUT_DESC desc{};
  if(FAILED(output->GetDesc(&desc))||desc.Monitor!=monitor)continue;
  const auto bounds=desc.DesktopCoordinates;
  if(desc.Rotation!=DXGI_MODE_ROTATION_IDENTITY||rect.left<bounds.left||rect.top<bounds.top||
     rect.right>bounds.right||rect.bottom>bounds.bottom)return false;
  Com<IDXGIOutput1> display;
  Com<IDXGIOutputDuplication> duplication;
  if(FAILED(output->QueryInterface(IID_IDXGIOutput1,(void**)&display.p))||
     FAILED(display->DuplicateOutput(device.p,&duplication.p)))return false;
  Com<IDXGIResource> resource;
  DXGI_OUTDUPL_FRAME_INFO info{};
  if(FAILED(duplication->AcquireNextFrame(32,&info,&resource.p)))return false;
  struct Lease{IDXGIOutputDuplication* d;~Lease(){d->ReleaseFrame();}} lease{duplication.p};
  Com<ID3D11Texture2D> desktop;
  if(!resource.p||FAILED(resource->QueryInterface(IID_ID3D11Texture2D,(void**)&desktop.p)))return false;
  D3D11_TEXTURE2D_DESC spec{};
  desktop->GetDesc(&spec);
  if(spec.Format!=DXGI_FORMAT_B8G8R8A8_UNORM)return false;
  spec.Width=rect.right-rect.left;spec.Height=rect.bottom-rect.top;
  spec.Usage=D3D11_USAGE_STAGING;spec.BindFlags=0;spec.MiscFlags=0;
  spec.CPUAccessFlags=D3D11_CPU_ACCESS_READ;
  Com<ID3D11Texture2D> staging;
  if(FAILED(device->CreateTexture2D(&spec,nullptr,&staging.p)))return false;
  D3D11_BOX crop{UINT(rect.left-bounds.left),UINT(rect.top-bounds.top),0,
                  UINT(rect.right-bounds.left),UINT(rect.bottom-bounds.top),1};
  context->CopySubresourceRegion(staging.p,0,0,0,0,desktop.p,0,&crop);
  D3D11_MAPPED_SUBRESOURCE data{};
  if(FAILED(context->Map(staging.p,0,D3D11_MAP_READ,0,&data)))return false;
  bool ok=false;
  {
   Gdiplus::Bitmap bitmap(spec.Width,spec.Height,data.RowPitch,PixelFormat32bppRGB,(BYTE*)data.pData);
   ok=bitmap.GetLastStatus()==Gdiplus::Ok&&
      graphics.DrawImage(&bitmap,0,0,width,height)==Gdiplus::Ok;
  }
  context->Unmap(staging.p,0);
  return ok;
 }
}
}
