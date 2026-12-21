package main

import (
	"encoding/json"
	"strings"
	"testing"
)

func TestDesktopProtocol(t *testing.T) {
	item := `{"type":"function_call","namespace":"desktop","name":"scroll","arguments":"{\"value\":\"down\"}","call_id":"call_a","status":"completed"}`
	wrap := func(body string) string {
		return `data: {"type":"response.completed","response":{"status":"completed","output":[` + body + `]}}` + "\n"
	}
	var call *desktopCall
	if _, err := readReply(strings.NewReader(wrap(item)), &call); err != nil || call == nil || call.ID != "call_a" {
		t.Fatal("missing completed tool request")
	}
	if _, err := stream(strings.NewReader(wrap(item))); err == nil {
		t.Fatal("ordinary chat accepted an action")
	}
	for _, bad := range []string{item + "," + item, strings.Replace(item,"scroll","shell",1),
		strings.Replace(item,"desktop","other",1), strings.Replace(item,"completed","incomplete",1)} {
		var got *desktopCall
		if _, err := readReply(strings.NewReader(wrap(bad)), &got); err == nil || got != nil {
			t.Fatal("invalid action accepted")
		}
	}
	q := request{Desktop:true, Model:"fixture", History:[]desktopTurn{{*call, `{"controls":[]}`}}}
	b, err := planRequest(q, "user task")
	var data map[string]any
	if err != nil || json.Unmarshal(b,&data) != nil || data["store"] != false || data["stream"] != true ||
		data["parallel_tool_calls"] != false || data["tools"].([]any)[0].(map[string]any)["type"] != "namespace" {
		t.Fatal("bad request")
	}
	input := data["input"].([]any)
	if len(input) != 3 || input[1].(map[string]any)["call_id"] != input[2].(map[string]any)["call_id"] ||
		input[2].(map[string]any)["type"] != "function_call_output" {
		t.Fatal("tool history mismatch")
	}
	q.History = append(q.History,q.History[0])
	if _, err := planRequest(q,"user task"); err == nil { t.Fatal("duplicate id") }
}
