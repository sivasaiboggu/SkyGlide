#pragma once
#include <string>

namespace Endpoints {
struct Target {
 std::string host, base;
 unsigned short port=443;
 bool local=false;
 explicit operator bool()const{return !host.empty();}
};

// No auth in URLs, ambiguous IP syntax, traversal, encoded separators or redirects.
// The entire canonical provider value is also the credential's scope.
inline Target custom(const std::string& url){
 bool loop=url.rfind("http://127.0.0.1:",0)==0;
 if(!loop&&url.rfind("https://",0)!=0)return {};
 if(url.size()>200)return {};
 auto start=loop?7u:8u;
 auto end=url.find('/',start);
 if(end==std::string::npos)return {};
 auto host=url.substr(start,end-start),path=url.substr(end);
 if(path.find_first_not_of("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789/_-")!=std::string::npos||
    path.find("//")!=std::string::npos||path.back()=='/')return {};
 unsigned port=443;
 auto sep=host.find(':');
 if(sep!=std::string::npos){
  auto digits=host.substr(sep+1);
  if(digits.empty()||digits.size()>5||digits[0]=='0'||digits.find_first_not_of("0123456789")!=std::string::npos)return {};
  port=0;
  for(auto ch:digits)port=port*10+ch-'0';
  if(port>65535)return {};
  host.resize(sep);
 }
 if(host.empty()||host.front()=='.'||host.back()=='.'||host.find("..")!=std::string::npos||
    host.find_first_not_of("abcdefghijklmnopqrstuvwxyz0123456789.-")!=std::string::npos)return {};
 if(!loop&&(host.find('.')==std::string::npos||host.find_first_of("abcdefghijklmnopqrstuvwxyz")==std::string::npos))return {};
 return {host,path,static_cast<unsigned short>(port),loop};
}
inline Target chat(const std::string& id){
 if(id=="router")return {"openrouter.ai","/api/v1"};
 if(id=="deepseek")return {"api.deepseek.com",""};
 if(id=="cloud")return {"api.openai.com","/v1"};
 if(id=="claude")return {"api.anthropic.com","/v1"};
 if(id=="gemini")return {"generativelanguage.googleapis.com","/v1beta/openai"};
 if(id=="local")return {"127.0.0.1","/api",11434,true};
 if(id=="studio")return {"127.0.0.1","/v1",1234,true};
 return custom(id);
}
}
