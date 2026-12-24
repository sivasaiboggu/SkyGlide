// SkyAccount handles one explicit request over inherited pipes. No credentials
// are returned to the WebView, written to logs or put on the command line.
package main

import (
	"bufio"
	"bytes"
	"context"
	"crypto"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math/big"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"time"
)

const auth = "https://auth.openai.com"
const api = "https://api.openai.com/v1"

var client = &http.Client{Timeout: 75 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
var invalid = errors.New("invalid response")
var codec = base64.RawURLEncoding

// The key source is replaceable in tests so token checks never need the network.
type jwk struct{ Kty, Kid, E, N string }
type keySet struct{ Keys []jwk }

var fetchKeys = func() keySet {
	var keys keySet
	read(auth+"/.well-known/jwks.json", nil, "", &keys)
	return keys
}

type profile struct {
	Host, Client, Subject, Label, ID, Access, Refresh, Scope string
	Until                                                    int64
}
type request struct {
	Action, Model, Text, Instructions, Image string
	Desktop bool
	History []desktopTurn
}
type model struct {
	Slug       string
	Name       string `json:"display_name"`
	Visibility string
}
type result struct {
	Call *desktopCall `json:",omitempty"`
	Label, Answer, Notice string
	Registered, Sharing   bool
	Models                []model
}
type grant struct {
	Access  string `json:"access_token"`
	ID      string `json:"id_token"`
	Refresh string `json:"refresh_token"`
	Scope   *string
	Expires int64 `json:"expires_in"`
}

func must(err error) {
	if err != nil {
		panic(invalid)
	}
}
func need(ok bool) {
	if !ok {
		panic(invalid)
	}
}
func random() string {
	var b [32]byte
	_, err := rand.Read(b[:])
	must(err)
	return codec.EncodeToString(b[:])
}
func sum(s string) []byte { v := sha256.Sum256([]byte(s)); return v[:] }
func requestHTTP(endpoint string, body string, token string) (io.ReadCloser, error) {
	method := "GET"
	if body != "" {
		method = "POST"
	}
	req, err := http.NewRequest(method, endpoint, strings.NewReader(body))
	if err != nil {
		return nil, err
	}
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	if body != "" {
		typ := "application/x-www-form-urlencoded"
		if endpoint == api+"/responses" {
			typ = "application/json"
		}
		req.Header.Set("Content-Type", typ)
	}
	req.Header.Set("Accept", "application/json")
	if endpoint == api+"/responses" {
		req.Header.Set("Accept", "text/event-stream")
	}
	res, err := client.Do(req)
	if err != nil {
		return nil, err
	}
	if res.StatusCode != 200 {
		res.Body.Close()
		return nil, httpNotice(res.StatusCode)
	}
	return res.Body, nil
}
func read(endpoint string, form url.Values, token string, out any) {
	body, err := requestHTTP(endpoint, form.Encode(), token)
	must(err)
	defer body.Close()
	must(json.NewDecoder(io.LimitReader(body, 4<<20)).Decode(out))
}

func verify(raw, issued, nonce string) (string, string) {
	parts := strings.Split(raw, ".")
	need(len(parts) == 3)
	decode := func(s string) []byte { v, e := codec.DecodeString(s); must(e); return v }
	var header struct{ Kid, Alg string }
	must(json.Unmarshal(decode(parts[0]), &header))
	need(header.Alg == "RS256" && header.Kid != "")
	keys := fetchKeys()
	verified := false
	for _, k := range keys.Keys {
		if k.Kty != "RSA" || k.Kid != header.Kid {
			continue
		}
		key := rsa.PublicKey{N: new(big.Int).SetBytes(decode(k.N)), E: int(new(big.Int).SetBytes(decode(k.E)).Int64())}
		must(rsa.VerifyPKCS1v15(&key, crypto.SHA256, sum(parts[0]+"."+parts[1]), decode(parts[2])))
		verified = true
		break
	}
	need(verified)
	var c struct {
		Sub, Email, Iss, Nonce, Azp string
		Aud                         any
		Exp                         int64
	}
	must(json.Unmarshal(decode(parts[1]), &c))
	audience := c.Aud == issued
	if list, ok := c.Aud.([]any); ok {
		for _, a := range list {
			if a == issued {
				audience = true
			}
		}
	}
	need(audience && (c.Azp == "" || c.Azp == issued) && c.Iss == auth && c.Sub != "" && c.Exp > time.Now().Unix() && (nonce == "" || c.Nonce == nonce))
	if c.Email == "" {
		c.Email = "Connected account"
	}
	return c.Sub, c.Email
}
func (p *profile) exchange(v url.Values, nonce string) {
	v.Set("client_id", p.Client)
	v.Set("resource", api)
	var g grant
	read(auth+"/api/accounts/oauth/token", v, "", &g)
	need(strings.TrimSpace(g.Access) != "" && g.Expires > 0 && g.Expires <= (1<<63-1)-time.Now().Unix())
	if nonce != "" || g.ID != "" {
		subject, label := verify(g.ID, p.Client, nonce)
		if p.Subject != "" && p.Subject != subject {
			panic(accountNotice("Different account selected. Sign out and choose another account first."))
		}
		p.Subject = subject
		p.Label = label
		p.ID = "" // Do not retain a verified ID token.
	}
	if g.Refresh != "" || nonce != "" {
		p.Refresh = g.Refresh
	}
	if g.Scope != nil {
		p.Scope = *g.Scope
	} else if nonce != "" {
		p.Scope = ""
	}
	p.Access = g.Access
	p.Until = time.Now().Unix() + g.Expires
	p.save()
}

// A loopback browser return must identify this one pending sign-in.
func callbackQuery(r *http.Request, host, state, clientID string) (url.Values, bool) {
	if r.Method != http.MethodGet || r.Host != host || r.URL.IsAbs() || r.URL.EscapedPath() != "/auth/callback" {
		return nil, false
	}
	q, err := url.ParseQuery(r.URL.RawQuery)
	if err != nil || len(q["state"]) != 1 || q.Get("state") != state || len(q["client_id"]) > 1 {
		return nil, false
	}
	if q.Has("error") {
		return q, len(q["error"]) == 1 && !q.Has("code")
	}
	id := q.Get("client_id")
	if clientID == "" && (strings.TrimSpace(id) == "" || id == "dynamic_agent_client") {
		return nil, false
	}
	if clientID != "" && q.Has("client_id") && id != clientID {
		return nil, false
	}
	return q, len(q["code"]) == 1 && strings.TrimSpace(q.Get("code")) != ""
}

func (p *profile) connect(launch func(string)) {
	ln, err := net.Listen("tcp4", "127.0.0.1:0")
	must(err)
	defer ln.Close()
	callback := "http://" + ln.Addr().String() + "/auth/callback"
	state, nonce, verifier := random(), random(), random()
	args := url.Values{"client_id": {p.Client}, "ext_agent_host_id": {p.Host}, "response_type": {"code"}, "redirect_uri": {callback},
		"scope": {"openid profile email offline_access resource.invoke chatgpt.tokens.use.direct"}, "resource": {api}, "state": {state}, "nonce": {nonce},
		"code_challenge_method": {"S256"}, "code_challenge": {codec.EncodeToString(sum(verifier))}}
	if p.Client == "" {
		args.Set("client_id", "dynamic_agent_client")
		args.Set("agent_name_hint", "SkyGlide")
	}
	ch := make(chan url.Values, 1)
	registered := p.Client
	srv := &http.Server{ReadTimeout: 4 * time.Second, WriteTimeout: 4 * time.Second, MaxHeaderBytes: 16384, Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		q, accepted := callbackQuery(r, ln.Addr().String(), state, registered)
		if !accepted {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("Referrer-Policy", "no-referrer")
		w.Header().Set("Content-Type", "text/plain")
		fmt.Fprint(w, "Return to SkyGlide to check your connection.")
		select {
		case ch <- q:
		default:
		}
	})}
	go srv.Serve(ln)
	defer srv.Close()
	launch(auth + "/api/accounts/authorize?" + args.Encode())
	select {
	case q := <-ch:
		ctx, cancel := context.WithTimeout(context.Background(), time.Second)
		defer cancel()
		srv.Shutdown(ctx)
		if q.Get("error") == "3p_delegated_access_policy_denied" || q.Get("error_code") == "3p_delegated_access_policy_denied" {
			panic(accountNotice("Your workspace denied plan access. Check external access with your admin or continue with local commands."))
		}
		if q.Get("error") == "access_denied" {
			panic(accountNotice("Permission declined. Reconnect when ready."))
		}
		need(!q.Has("error") && len(q["code"]) == 1 && q.Get("code") != "")
		id := q.Get("client_id")
		if p.Client == "" {
			need(id != "" && id != "dynamic_agent_client")
			p.Client = id
			p.save()
		} else {
			need(id == "" || id == p.Client)
		}
		p.exchange(url.Values{"grant_type": {"authorization_code"}, "code": {q.Get("code")}, "code_verifier": {verifier}, "redirect_uri": {callback}}, nonce)
	case <-time.After(180 * time.Second):
		panic(accountNotice("Browser sign-in timed out. Start again on this PC."))
	}
}
func (p *profile) sharing() bool {
	return p.Client != "" && p.Subject != "" && p.Access != "" && strings.Contains(" "+p.Scope+" ", " chatgpt.tokens.use.direct ")
}
func (p *profile) access() string {
	need(p.sharing())
	if p.Until <= time.Now().Unix()+90 {
		need(p.Refresh != "")
		p.exchange(url.Values{"grant_type": {"refresh_token"}, "refresh_token": {p.Refresh}}, "")
	}
	need(p.sharing() && p.Until > time.Now().Unix())
	return p.Access
}
func (p *profile) logout() bool {
	confirmed := false
	if p.Refresh != "" {
		v := url.Values{"token": {p.Refresh}, "token_type_hint": {"refresh_token"}, "client_id": {p.Client}}
		for i := 0; i < 2; i++ {
			body, e := requestHTTP(auth+"/api/accounts/oauth/revoke", v.Encode(), "")
			if e == nil {
				body.Close()
				confirmed = true
				break
			}
			time.Sleep(time.Second)
		}
	}
	*p = profile{Host: p.Host, Client: p.Client, Subject: p.Subject}
	p.save()
	return confirmed
}

// A single explicitly previewed JPEG is the only supported image input.
func userContent(q request) (any, error) {
	if len(q.Text) > 30000 || len(q.Instructions) > 6000 {
		return nil, invalid
	}
	if q.Image == "" {
		return q.Text, nil
	}
	if len(q.Image) > 1900000 {
		return nil, invalid
	}
	data, err := base64.StdEncoding.Strict().DecodeString(q.Image)
	if err != nil || !bytes.HasPrefix(data, []byte{0xff, 0xd8, 0xff}) || !bytes.HasSuffix(data, []byte{0xff, 0xd9}) {
		return nil, invalid
	}
	return []map[string]string{{"type": "input_text", "text": q.Text}, {"type": "input_image", "image_url": "data:image/jpeg;base64," + q.Image}}, nil
}

func stream(r io.Reader) (string, error) {
	return readReply(r, nil)
}

func readReply(r io.Reader, call **desktopCall) (string, error) {
	s := bufio.NewScanner(io.LimitReader(r, 8<<20))
	s.Buffer(nil, 2<<20)
	var reply strings.Builder
	for s.Scan() {
		if !bytes.HasPrefix(s.Bytes(), []byte("data:")) {
			continue
		}
		var ev struct {
			Type, Delta string
			Response    struct {
				Status     string
				Error      any
				Incomplete any `json:"incomplete_details"`
				Output     []struct {
					desktopCall
					Type, Role, Status string
					Content            []struct{ Type, Text string }
				}
			}
		}
		if json.Unmarshal(s.Bytes()[5:], &ev) != nil {
			return "", invalid
		}
		switch ev.Type {
		case "response.output_text.delta":
			reply.WriteString(ev.Delta)
		case "response.completed":
			r := ev.Response
			if r.Status != "completed" || r.Error != nil || r.Incomplete != nil {
				return "", invalid
			}
			text := ""
			var selected *desktopCall
			for _, item := range r.Output {
				if item.Type == "reasoning" {
					continue
				}
				if selected != nil {
					return "", invalid
				}
				if item.Type == "function_call" {
					if call == nil || text != "" || reply.Len() != 0 || item.Status != "completed" || !item.valid() {
						return "", invalid
					}
					c := item.desktopCall
					selected = &c
					continue
				}
				if text != "" || item.Type != "message" || item.Role != "assistant" || item.Status != "completed" ||
					len(item.Content) != 1 || item.Content[0].Type != "output_text" {
					return "", invalid
				}
				text = item.Content[0].Text
				if len(text) > 60000 || strings.TrimSpace(text) == "" {
					return "", invalid
				}
			}
			if selected != nil {
				*call = selected
				return "", nil
			}
			if text == "" || (reply.Len() > 0 && reply.String() != text) {
				return "", invalid
			}
			return text, nil
		case "response.failed", "error", "response.incomplete", "response.refusal.delta", "response.refusal.done":
			return "", invalid
		}
		if reply.Len() > 60000 {
			return "", invalid
		}
	}
	return "", invalid
}
func path() string {
	dir, err := os.UserConfigDir()
	must(err)
	return filepath.Join(dir, "SkyGlide", "account.bin")
}
func (p *profile) save() {
	data, e := json.Marshal(p)
	must(e)
	dest := path()
	must(os.MkdirAll(filepath.Dir(dest), 0700))
	tmp, e := os.CreateTemp(filepath.Dir(dest), "session-")
	must(e)
	defer os.Remove(tmp.Name())
	_, e = tmp.Write(protect(data, true))
	must(e)
	must(tmp.Close())
	must(os.Rename(tmp.Name(), dest))
}
func main() {
 if len(os.Args)==2 && os.Args[1]=="--pair" {
  phoneServer(privateAddress(),"",os.Stdout,15*time.Minute,os.Stdin)
  return
 }
	if len(os.Args) == 2 && os.Args[1] == "--mcp" {
		serveMCP(os.Stdin, os.Stdout, mcpDevice)
		return
	}
	defer func() {
		if reason := recover(); reason != nil {
			data, _ := json.Marshal(map[string]string{"Notice": failureNotice(reason)})
			os.Stdout.Write(data)
		}
	}()
	var q request
	must(json.NewDecoder(io.LimitReader(os.Stdin, 2<<20)).Decode(&q))
	if q.Action == "phone" {
		status, err := phoneExchange(privateAddress(),q.Text,os.Stdout,90*time.Second)
		if err!=nil { status="unavailable" }
		data,_:=json.Marshal(map[string]string{"status":status})
		os.Stdout.Write(data)
		return
	}
	if q.Action == "updates" || q.Action == "stageUpdate" {
		data, err := json.Marshal(maintain(q.Action))
		must(err)
		os.Stdout.Write(data)
		return
	}
	var p profile
	raw, err := os.ReadFile(path())
	if err == nil {
		must(json.Unmarshal(protect(raw, false), &p))
	} else if !os.IsNotExist(err) {
		panic(invalid)
	}
	var out result
	switch q.Action {
	case "status":
	case "connect", "renew":
		if q.Action == "renew" {
			need(p.Access != "" && p.Subject != "" && p.Client != "" && p.Host != "")
		} else {
			need(p.Access == "")
		}
		if p.Host == "" {
			b := sum(random())
			b[6] = b[6]&15 | 64
			b[8] = b[8]&63 | 128
			p.Host = fmt.Sprintf("urn:uuid:%x-%x-%x-%x-%x", b[:4], b[4:6], b[6:8], b[8:10], b[10:16])
			p.save()
		}
		p.connect(openBrowser)
	case "logout":
		if !p.logout() {
			out.Notice = "Cleared locally. Check the connection in ChatGPT Settings."
		}
	case "forget":
		need(p.Access == "")
		p = profile{Host: p.Host}
		p.save()
	case "models":
		var list struct{ Models []model }
		read(api+"/models", nil, p.access(), &list)
		for _, m := range list.Models {
			if m.Visibility == "list" && m.Slug != "" {
				out.Models = append(out.Models, m)
			}
		}
		if len(out.Models) == 0 {
			out.Notice = "No eligible models available."
		}
	case "ask":
		need(q.Model != "" && strings.TrimSpace(q.Text) != "")
		content, e := userContent(q)
		must(e)
		data, e := planRequest(q, content)
		must(e)
		body, e := requestHTTP(api+"/responses", string(data), p.access())
		must(e)
		defer body.Close()
		if q.Desktop {
			out.Answer, e = readReply(body, &out.Call)
		} else {
			out.Answer, e = stream(body)
		}
		must(e)
	default:
		panic(invalid)
	}
	out.Label = p.Label
	out.Registered = p.Client != ""
	out.Sharing = p.sharing()
	data, err := json.Marshal(out)
	must(err)
	os.Stdout.Write(data)
}
