#pragma once
#include <string>

namespace VoiceCapture {
// Both Windows Speech and the bundled recognizer use the same vocabulary.
// Never extract a command from the middle of an unrestricted utterance.
inline constexpr const wchar_t* shortcuts[]={L"stop",L"cancel",L"stop listening",L"show grid",L"list windows",
     L"snap left",L"snap right",L"maximize",L"minimize",L"scroll up",L"scroll down",
     L"close calculator",L"close paint",L"close notepad",L"open Chrome",L"open Notepad",L"open Calculator",L"open Paint",L"open Settings",
     L"open the browser",L"open Microsoft Edge",L"open Word",L"open Excel",L"open PowerPoint",
     L"open WhatsApp",L"open Spotify",L"open Brave",L"open VS Code",L"open Firefox",L"press tab",L"open Explorer",
     L"open the calculator",L"start calculator",L"open file explorer",L"open Edge",
     L"open Google Chrome",L"center",L"restore",L"maximize it",L"snap it left",L"snap it right",
     L"close this tab",L"close the active tab",L"close the current tab",L"close tab",L"new tab",L"open a new tab",L"next tab",
     L"previous tab",L"first tab",L"last tab",L"second tab",L"third tab",L"fourth tab",L"fifth tab",L"list tabs",L"reopen closed tab",L"refresh this page",L"go back",L"go forward",
     L"zoom in",L"zoom out",L"back",L"reload",L"copy",L"paste",L"undo",L"volume up",L"volume down",L"screenshot",L"lock computer",L"scroll to the top",L"scroll to the bottom",L"show desktop"};

inline std::wstring shortcutText(const std::wstring& raw){
 if(raw.empty()||raw.size()>4096)return {};
 std::wstring words;
 for(auto c:raw){
  if(c==L' '||c==L'\t'){
   if(!words.empty()&&words.back()!=L' ')words.push_back(L' ');
  }else words.push_back(c>=L'A'&&c<=L'Z'?c+32:c);
 }
 while(!words.empty()&&std::wstring(L" .!?").find(words.back())!=std::wstring::npos)words.pop_back();
 // Punctuation is only a separator at an explicit conjunction. Each
 // resulting clause must still match the fixed command grammar in full.
 for(auto join:{L", and then ",L", then ",L", and ",L" and then ",L" and "}){
  size_t at=0;
  while((at=words.find(join,at))!=std::wstring::npos)words.replace(at,std::wstring(join).size(),L" then ");
 }
 std::wstring result;
 size_t pos=0;
 for(int count=0;count<64;count++){
  auto end=words.find(L" then ",pos);
  auto part=words.substr(pos,end==std::wstring::npos?end:end-pos);
  if(end!=std::wstring::npos&&part.size()>=4&&part.compare(part.size()-4,4,L" and")==0)part.resize(part.size()-4);
  bool found=false;
  for(auto phrase:shortcuts){
   std::wstring key(phrase);
   for(auto& c:key)if(c>=L'A'&&c<=L'Z')c+=32;
   if(key==part){found=true;break;}
  }
  if(!found||((part==L"stop"||part==L"stop listening"||part==L"cancel")&&(count||end!=std::wstring::npos)))return {};
  if(count)result+=L" then ";
  result+=part;
  if(end==std::wstring::npos)return result;
  pos=end+6;
 }
 return {};
}
}
