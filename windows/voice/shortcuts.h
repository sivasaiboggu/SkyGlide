#pragma once
#include <string>

namespace VoiceCapture {
// Recovery never creates an action. Keep only a small, public suggestion.
// A partial, an empty/noisy result and a manual language never take this path.
inline bool tryLanguageDetection(bool automatic,bool preview,int state,size_t samples){
 return automatic&&!preview&&state==1&&samples>=4800&&samples<=64000;
}
inline bool publicSuggestion(const std::wstring& text){
 for(auto word:{L"scroll down",L"scroll up",L"new tab",L"next tab",L"previous tab",
                L"zoom in",L"zoom out",L"open calculator",L"open notepad",L"open chrome"})
  if(text==word)return true;
 return false;
}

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

inline bool localProfile(const std::string& name){
 for(auto locale:{"local:en","local:hi","local:te"})
  if(name==locale||name==std::string(locale)+":small")return true;
 return false;
}

inline std::wstring shortcutText(const std::wstring& raw){
 if(raw.empty()||raw.size()>4096)return {};
 std::wstring words;
 for(auto c:raw){
  if(c==L' '||c==L'\t'){
   if(!words.empty()&&words.back()!=L' ')words.push_back(L' ');
  }else words.push_back(c>=L'A'&&c<=L'Z'?c+32:c);
 }
 while(!words.empty()&&std::wstring(L" .!?।").find(words.back())!=std::wstring::npos)words.pop_back();
 // Preserve the wake prefix for the session gate. Translated aliases
 // must cover the whole utterance. They never grant arbitrary dictation.
 std::wstring prefix;
 for(std::wstring wake:{L"hey sky glide",L"hey skyglide",L"skyglide",L"sky glide",L"hey glide"}){
  if(words==wake)return L"hey skyglide";
  if(words.size()>wake.size()&&words.rfind(wake,0)==0&&std::wstring(L" ,.").find(words[wake.size()])!=std::wstring::npos){
   words.erase(0,words.find_first_not_of(L" ,.",wake.size()));
   prefix=L"hey skyglide ";break;
  }
 }
 for(auto cancel:{L"please stop",L"रुको",L"रुक जाओ",L"बंद करो",L"सुनना बंद करो",L"ఆపు",L"ఆగు",L"ఆపండి",L"వినడం ఆపు",L"ruko",L"aapu",L"aagu"})
  if(words==cancel)return L"stop";
 for(auto alias:{L"कैलकुलेटर खोलो",L"कैलकुलेटर खोलें",L"క్యాలిక్యులేటర్ తెరువు",L"క్యాలిక్యులేటర్ తెరవండి"})
  if(words==alias)return prefix+L"open calculator";
 for(auto alias:{L"क्रोम खोलो",L"क्रोम खोलें",L"క్రోమ్ తెరువు",L"క్రోమ్ తెరవండి"})
  if(words==alias)return prefix+L"open chrome";
 for(auto alias:{L"अगला टैब",L"తదుపరి ట్యాబ్"})if(words==alias)return prefix+L"next tab";
 for(auto alias:{L"पिछला टैब",L"మునుపటి ట్యాబ్"})if(words==alias)return prefix+L"previous tab";
 for(auto alias:{L"नीचे स्क्रॉल करें",L"नीचे स्क्रोल करो",L"కిందకు స్క్రోల్ చేయండి",L"కిందకి స్క్రోల్ చేయండి",L"नीचे स्क्रॉल करो",L"नीचे scroll करो",L"కిందకి స్క్రోల్ చేయి",L"కిందకి scroll చేయి",L"scroll down చేయి",L"neeche scroll karo",L"kinda scroll cheyi"})
  if(words==alias)return prefix+L"scroll down";
 for(auto alias:{L"ऊपर स्क्रॉल करें",L"ऊपर स्क्रोल करो",L"పైకి స్క్రోల్ చేయండి",L"ऊपर स्क्रॉल करो",L"ऊपर scroll करो",L"పైకి స్క్రోల్ చేయి",L"పైకి scroll చేయి",L"scroll up చేయి",L"upar scroll karo",L"paiki scroll cheyi"})
  if(words==alias)return prefix+L"scroll up";
 for(auto alias:{L"नई टैब खोलो",L"नया टैब खोलें",L"కొత్త ట్యాబ్ తెరవండి",L"नया टैब खोलो",L"కొత్త ట్యాబ్ తెరువు",L"new tab kholo",L"new tab open cheyi"})
  if(words==alias)return prefix+L"new tab";
 if(words==L"go to sleep"||(!prefix.empty()&&words==L"wake up"))return prefix+words;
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
  if(end==std::wstring::npos)return prefix+result;
  pos=end+6;
 }
 return {};
}
}
