package main

import (
	"context"
	"strings"
	"testing"
)

func TestMCPProtocol(t *testing.T) {
	input := `{"jsonrpc":"2.0","id":1,"method":"initialize"}
{"jsonrpc":"2.0","method":"notifications/initialized"}
{"jsonrpc":"2.0","id":2,"method":"tools/list"}
{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"skyglide_desktop","arguments":{"action":"shell"}}}
{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"skyglide_desktop","arguments":{"action":"notepad","path":"a"}}}
{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"skyglide_desktop","arguments":{"action":"controls"}}}
{"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":5}}
`
	var out strings.Builder
	var seen string
	serveMCP(strings.NewReader(input), &out, func(ctx context.Context, action string) (string, bool) {
		seen += action
		<-ctx.Done()
		return "", false
	})
	s := out.String()
	if strings.Count(s, "-32602") != 2 || !strings.Contains(s, "skyglide_desktop") || seen != "controls" || !strings.Contains(s, "Cancelled or expired") || strings.Count(s, "\n") != 5 {
		t.Fatal(s)
	}
}
