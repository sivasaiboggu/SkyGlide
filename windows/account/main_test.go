package main

import (
	"strings"
	"testing"
)

func TestHelperRoutes(t *testing.T) {
	for _, body := range []string{
		`{"Action":"updates"}`, `{"Action":"stageUpdate"}`,
		`{"Action":"phone","Text":"YouTube Music"}`,
	} {
		if _, err := readRequest(strings.NewReader(body)); err != nil {
			t.Errorf("valid helper request rejected: %s", body)
		}
	}
}

func TestRejectRemovedRoutes(t *testing.T) {
	for _, action := range []string{"status", "connect", "renew", "logout", "forget", "models", "ask"} {
		if _, err := readRequest(strings.NewReader(`{"Action":"` + action + `"}`)); err == nil {
			t.Errorf("unexpected helper route %s", action)
		}
	}
	for _, body := range []string{
		`{}`, `{"Action":"phone"}`, `{"Action":"phone","Text":"bad/path"}`,
		`{"Action":"updates","Text":"unexpected"}`, `{"Action":"updates","Model":"old"}`,
		`{"Action":"updates"}{}`, `{"Action":"updates"}` + strings.Repeat(" ", 1024),
	} {
		if _, err := readRequest(strings.NewReader(body)); err == nil {
			t.Fatal("unexpected helper input accepted")
		}
	}
}
