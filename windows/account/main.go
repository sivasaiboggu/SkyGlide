// SkyAccount retains its installed filename for phone handoff, MCP and updates.
// It never opens a browser, reads a user profile or handles model credentials.
package main

import (
	"bytes"
	"encoding/base64"
	"encoding/json"
	"errors"
	"io"
	"os"
	"time"
)

var invalid = errors.New("invalid response")
var codec = base64.RawURLEncoding

type request struct {
	Action string
	Text   string
}

// The parent writes a single small JSON message and closes the input pipe.
// Reject old clients and extra fields before starting any network operation.
func readRequest(in io.Reader) (request, error) {
	const limit = 1024
	data, err := io.ReadAll(io.LimitReader(in, limit+1))
	if err != nil || len(data) > limit {
		return request{}, invalid
	}
	var q request
	dec := json.NewDecoder(bytes.NewReader(data))
	dec.DisallowUnknownFields()
	if dec.Decode(&q) != nil || dec.Decode(new(any)) != io.EOF {
		return request{}, invalid
	}
	switch q.Action {
	case "phone":
		if appTitle.MatchString(q.Text) {
			return q, nil
		}
	case "updates", "stageUpdate":
		if q.Text == "" {
			return q, nil
		}
	}
	return request{}, invalid
}

func main() {
	if len(os.Args) == 2 && os.Args[1] == "--pair" {
		phoneServer(privateAddress(), "", os.Stdout, 15*time.Minute, os.Stdin)
		return
	}
	if len(os.Args) == 2 && os.Args[1] == "--mcp" {
		serveMCP(os.Stdin, os.Stdout, mcpDevice)
		return
	}
	if len(os.Args) != 1 {
		os.Exit(2)
	}
	q, err := readRequest(os.Stdin)
	if err != nil {
		os.Exit(2)
	}
	out := json.NewEncoder(os.Stdout)
	if q.Action == "phone" {
		status, err := phoneExchange(privateAddress(), q.Text, os.Stdout, 90*time.Second)
		if err != nil {
			status = "unavailable"
		}
		out.Encode(map[string]string{"status": status})
		return
	}
	out.Encode(maintain(q.Action))
}
