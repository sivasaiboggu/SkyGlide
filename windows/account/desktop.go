package main

import (
	"encoding/json"
	"regexp"
	"strings"
)

// Only the embedded client executes actions. The helper validates the wire
// protocol and rebuilds each turn from matched, bounded call/result pairs.
const maxTurns = 40

type desktopCall struct {
	ID        string `json:"call_id"`
	Namespace string `json:"namespace"`
	Name      string `json:"name"`
	Arguments string `json:"arguments"`
}
type desktopTurn struct {
	Call   desktopCall
	Output string
}

var callID = regexp.MustCompile(`^[A-Za-z0-9_-]{1,128}$`)
var operations = map[string]string{
	"read_screen": "Refresh visible controls. Use an empty string.",
	"highlight": "Point at a visible control using its latest id, then stop.",
	"click": "Request one click by latest control id. The client checks the user’s intent.",
	"type_text": "Request literal text explicitly dictated by the user for the focused field.",
	"scroll": "Request up or down.",
	"press_keys": "Request tab, shift tab, page up, page down, go back, or go forward.",
	"open_app": "Request a built-in app explicitly named by the user.",
	"ask_user": "Ask for missing information and stop.",
	"finish": "Summarize the observed result and any uncertainty. Stop.",
}

func (c desktopCall) valid() bool {
	var args map[string]any
	if c.Namespace != "desktop" || operations[c.Name] == "" || !callID.MatchString(c.ID) ||
		len(c.Arguments) > 4096 || json.Unmarshal([]byte(c.Arguments), &args) != nil || len(args) != 1 {
		return false
	}
	value, ok := args["value"].(string)
	return ok && len(value) <= 2000 && !strings.ContainsAny(value, "\x00\r\n")
}

func planRequest(q request, content any) ([]byte, error) {
	input := []map[string]any{{"role": "user", "content": content}}
	data := map[string]any{"model": q.Model, "instructions": q.Instructions, "store": false, "stream": true}
	if q.Desktop {
		if q.Image != "" || len(q.History) >= maxTurns {
			return nil, invalid
		}
		seen := map[string]bool{}
		for _, turn := range q.History {
			c := turn.Call
			if !c.valid() || seen[c.ID] || len(turn.Output) > 30000 || !json.Valid([]byte(turn.Output)) {
				return nil, invalid
			}
			seen[c.ID] = true
			input = append(input, map[string]any{"type": "function_call", "call_id": c.ID, "namespace": c.Namespace,
				"name": c.Name, "arguments": c.Arguments},
				map[string]any{"type": "function_call_output", "call_id": c.ID, "output": turn.Output})
		}
		var tools []any
		for _, name := range []string{"read_screen", "highlight", "click", "type_text", "scroll", "press_keys", "open_app", "ask_user", "finish"} {
			tools = append(tools, map[string]any{"type": "function", "name": name, "description": operations[name],
				"parameters": map[string]any{"type": "object", "properties": map[string]any{"value": map[string]string{"type": "string"}},
					"required": []string{"value"}, "additionalProperties": false}})
		}
		data["tools"] = []any{map[string]any{"type": "namespace", "name": "desktop",
			"description": "Request a reviewed Windows action or inspect visible controls.", "tools": tools}}
		data["parallel_tool_calls"] = false
	} else if len(q.History) != 0 {
		return nil, invalid
	}
	data["input"] = input
	return json.Marshal(data)
}
