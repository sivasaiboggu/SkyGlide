#include "../windows/endpoints.h"
#include <cassert>
int main(){
 using namespace Endpoints;
 assert(chat("router").host=="openrouter.ai" && chat("router").base=="/api/v1");
 assert(chat("deepseek").host=="api.deepseek.com" && chat("deepseek").base.empty());
 auto t=chat("https://example.org:8443/service/v1");
 assert(t && t.host=="example.org" && t.port==8443 && !t.local && t.base=="/service/v1");
 assert(chat("http://127.0.0.1:8080/v1").local);
 for(auto s:{"htps://example.com/v1","http://example.com/v1","http://127.0.0.1:8080@evil.org/v1",
             "https://a.b:65536/v1","https://foo.bar/a/../b","https://foo.bar/?secret","https://foo.bar/#token",
             "https://host.com/v1%0a","https://user@host.com/v1","https://secret:x@host.com/v1",
             "https://evil.org//host","https://evil.org/v1\r\n","unknown",""})assert(!chat(s));
}
