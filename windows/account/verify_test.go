package main

import (
	"crypto"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"encoding/json"
	"math/big"
	"strings"
	"testing"
	"time"
)

const testClient = "registered-client"

var testKey, _ = rsa.GenerateKey(rand.Reader, 2048)

func testKeys(kid string) keySet {
	return keySet{Keys: []jwk{{Kty: "RSA", Kid: kid,
		N: codec.EncodeToString(testKey.PublicKey.N.Bytes()),
		E: codec.EncodeToString(big.NewInt(int64(testKey.PublicKey.E)).Bytes())}}}
}

func claims(overrides map[string]any) map[string]any {
	c := map[string]any{
		"iss": auth, "aud": testClient, "sub": "subject-1", "email": "person@example.com",
		"nonce": "expected", "exp": time.Now().Add(time.Hour).Unix(),
	}
	for k, v := range overrides {
		if v == nil {
			delete(c, k)
		} else {
			c[k] = v
		}
	}
	return c
}

func signedToken(t *testing.T, kid string, c map[string]any) string {
	t.Helper()
	encode := func(v any) string {
		b, err := json.Marshal(v)
		if err != nil {
			t.Fatal(err)
		}
		return codec.EncodeToString(b)
	}
	input := encode(map[string]string{"alg": "RS256", "kid": kid}) + "." + encode(c)
	digest := sha256.Sum256([]byte(input))
	sig, err := rsa.SignPKCS1v15(rand.Reader, testKey, crypto.SHA256, digest[:])
	if err != nil {
		t.Fatal(err)
	}
	return input + "." + codec.EncodeToString(sig)
}

func withKeys(t *testing.T, keys keySet) {
	t.Helper()
	previous := fetchKeys
	fetchKeys = func() keySet { return keys }
	t.Cleanup(func() { fetchKeys = previous })
}

func rejected(t *testing.T, call func()) {
	t.Helper()
	defer func() {
		if recover() == nil {
			t.Fatal("token was accepted")
		}
	}()
	call()
}

func parts(token string) []string {
	p := strings.Split(token, ".")
	if len(p) != 3 {
		panic("test token is not a JWT")
	}
	return p
}

func TestVerifyAcceptsThisSignIn(t *testing.T) {
	withKeys(t, testKeys("key-1"))
	subject, label := verify(signedToken(t, "key-1", claims(nil)), testClient, "expected")
	if subject != "subject-1" || label != "person@example.com" {
		t.Fatalf("unexpected identity: %q %q", subject, label)
	}
}

func TestVerifyAcceptsAudienceList(t *testing.T) {
	withKeys(t, testKeys("key-1"))
	token := signedToken(t, "key-1", claims(map[string]any{"aud": []any{"other", testClient}, "azp": testClient}))
	if subject, _ := verify(token, testClient, "expected"); subject != "subject-1" {
		t.Fatalf("unexpected subject: %q", subject)
	}
}

func TestVerifyAcceptsMissingNonceWhenNotRequested(t *testing.T) {
	withKeys(t, testKeys("key-1"))
	token := signedToken(t, "key-1", claims(map[string]any{"nonce": nil, "azp": nil}))
	if subject, _ := verify(token, testClient, ""); subject != "subject-1" {
		t.Fatalf("unexpected subject: %q", subject)
	}
}

func TestVerifyRejectsBadClaims(t *testing.T) {
	withKeys(t, testKeys("key-1"))
	for name, c := range map[string]map[string]any{
		"expired":         claims(map[string]any{"exp": time.Now().Add(-time.Minute).Unix()}),
		"wrong nonce":     claims(map[string]any{"nonce": "other"}),
		"wrong audience":  claims(map[string]any{"aud": "another-client"}),
		"wrong issuer":    claims(map[string]any{"iss": "https://example.com"}),
		"wrong azp":       claims(map[string]any{"azp": "another-client"}),
		"empty subject":   claims(map[string]any{"sub": ""}),
		"missing subject": claims(map[string]any{"sub": nil}),
	} {
		t.Run(name, func(t *testing.T) {
			rejected(t, func() { verify(signedToken(t, "key-1", c), testClient, "expected") })
		})
	}
}

func TestVerifyRejectsUnknownKey(t *testing.T) {
	withKeys(t, testKeys("key-1"))
	rejected(t, func() { verify(signedToken(t, "other-kid", claims(nil)), testClient, "expected") })
}

func TestVerifyRejectsNonRsaAlgorithm(t *testing.T) {
	withKeys(t, testKeys("key-1"))
	token := parts(signedToken(t, "key-1", claims(nil)))
	header := codec.EncodeToString([]byte(`{"alg":"HS256","kid":"key-1"}`))
	rejected(t, func() { verify(header+"."+token[1]+"."+token[2], testClient, "expected") })
}

func TestVerifyRejectsTampering(t *testing.T) {
	withKeys(t, testKeys("key-1"))
	token := parts(signedToken(t, "key-1", claims(nil)))

	flipped := []byte(token[2])
	flipped[len(flipped)-2] ^= 1
	rejected(t, func() { verify(token[0]+"."+token[1]+"."+string(flipped), testClient, "expected") })

	other := parts(signedToken(t, "key-1", claims(map[string]any{"sub": "subject-2"})))
	rejected(t, func() { verify(token[0]+"."+other[1]+"."+token[2], testClient, "expected") })
}
