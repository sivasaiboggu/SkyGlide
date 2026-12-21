// One MCP call, one visible decision. Only literal names reach this helper.
// Never dispatch transcript text, screen contents, scripts or arbitrary paths.
int reviewedTool(const string& op){
 static const map<string,wstring> labels={
  {"controls",L"Share visible button and link labels and positions with the connected client"},
  {"page_up",L"Page up in this browser"},{"page_down",L"Page down in this browser"},
  {"calculator",L"Open Calculator"},{"notepad",L"Open Notepad"},{"paint",L"Open Paint"},
  {"flowchart",L"Open the flowchart editor"},{"chart",L"Open the bar chart editor"}
 };
 auto action=labels.find(op);
 if(action==labels.end())return 1;
 bool inspect=op=="controls",pageKey=op=="page_up"||op=="page_down";
 HWND w=GetForegroundWindow();
 DWORD pid=processId(w);
 wstring description=action->second;
 string original;
 if(inspect||pageKey){
  if(!appWindow(w)||!region(w,area)||protectedFocus()||(pageKey&&!browserWindow(w)))return 1;
  original=title(w);
  description+=L"\n\nWindow: "+wide(original);
 }
 description+=L"\n\nApprove only if you requested this in your MCP client. Never share private information.";
 auto start=GetTickCount64();
 if(MessageBoxW(nullptr,description.c_str(),L"SkyGlide · External request",MB_YESNO|MB_DEFBUTTON2|MB_ICONQUESTION|MB_TOPMOST)!=IDYES ||
    GetTickCount64()-start>40000)return 1;
 auto current=[&](){return GetForegroundWindow()==w&&appWindow(w)&&pid==processId(w)&&title(w)==original&&!protectedFocus();};
 string result;
 if(inspect||pageKey){
  if(!current())return 1;
  if(inspect){
   result=controls(w,true);
   if(!current())return 1;
  }else{
   if(!browserWindow(w)||!current()||!shortcut({WORD(op=="page_up"?VK_PRIOR:VK_NEXT)}))return 1;
   result="Page key sent. The scroll outcome is unverified.";
  }
 }else{
  bool opened=op=="chart"||op=="flowchart"?Player::launch("studio",op=="chart"?"bar chart":"flowchart") : ::launch(op);
  if(!opened)return 1;
  result="Launch requested. Check the opened app.";
 }
 DWORD written=0;
 return WriteFile(GetStdHandle(STD_OUTPUT_HANDLE),result.data(),DWORD(result.size()),&written,nullptr)&&written==result.size()?0:1;
}
