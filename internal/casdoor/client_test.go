package casdoor

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
)

func TestSubject(t *testing.T) {
	if got := Subject(781); got != "wenmo-781" {
		t.Fatalf("Subject(781) = %q", got)
	}
}

func TestEnsureUserCreatesThenUpdatesPassword(t *testing.T) {
	var mu sync.Mutex
	users := map[string]map[string]any{}
	var addBodies []map[string]any
	var updateQueries []string
	var updateBodies []map[string]any
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/api/login":
			http.SetCookie(w, &http.Cookie{Name: "casdoor_session_id", Value: "test", Path: "/"})
			_, _ = w.Write([]byte(`{"status":"ok","data":"wenmo/wenmo_sync"}`))
			return
		default:
			cookie, err := r.Cookie("casdoor_session_id")
			if err != nil || cookie.Value != "test" {
				_, _ = w.Write([]byte(`{"status":"error","msg":"Please sign in first"}`))
				return
			}
		}
		switch r.URL.Path {
		case "/api/get-user":
			id := r.URL.Query().Get("id")
			mu.Lock()
			user, ok := users[id]
			mu.Unlock()
			if !ok {
				_, _ = w.Write([]byte(`{"status":"ok","data":null}`))
				return
			}
			data, _ := json.Marshal(user)
			_, _ = w.Write([]byte(`{"status":"ok","data":` + string(data) + `}`))
		case "/api/add-user":
			var body map[string]any
			if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
				t.Errorf("decode add-user: %v", err)
				return
			}
			mu.Lock()
			addBodies = append(addBodies, body)
			users[body["owner"].(string)+"/"+body["name"].(string)] = body
			mu.Unlock()
			_, _ = w.Write([]byte(`{"status":"ok","data":true}`))
		case "/api/update-user":
			var body map[string]any
			if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
				t.Errorf("decode update-user: %v", err)
				return
			}
			mu.Lock()
			updateQueries = append(updateQueries, r.URL.RawQuery)
			updateBodies = append(updateBodies, body)
			mu.Unlock()
			_, _ = w.Write([]byte(`{"status":"ok","data":true}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer server.Close()

	client := New(Config{APIURL: server.URL, Org: "wenmo", App: "app-wenmo", Username: "wenmo_sync", Password: "pass"})
	user := User{
		ID: "wenmo-9001", Owner: "wenmo", Name: "newuser", DisplayName: "新用户",
		PasswordHash: "$2a$10$abcdefghijklmnopqrstuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuu",
	}
	if err := client.EnsureUser(context.Background(), user); err != nil {
		t.Fatalf("first EnsureUser: %v", err)
	}
	mu.Lock()
	if len(addBodies) != 1 {
		t.Fatalf("add-user calls = %d, want 1", len(addBodies))
	}
	if addBodies[0]["id"] != user.ID || addBodies[0]["passwordType"] != "bcrypt" ||
		addBodies[0]["password"] != user.PasswordHash {
		t.Fatalf("unexpected add-user body: %#v", addBodies[0])
	}
	mu.Unlock()

	user.PasswordHash = "$2a$10$zzzzzzzzzzzzzzzzzzzzuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuu"
	if err := client.EnsureUser(context.Background(), user); err != nil {
		t.Fatalf("second EnsureUser: %v", err)
	}
	mu.Lock()
	defer mu.Unlock()
	if len(addBodies) != 1 {
		t.Fatalf("existing user should not be added again: %d", len(addBodies))
	}
	if len(updateBodies) != 1 {
		t.Fatalf("update-user calls = %d, want 1", len(updateBodies))
	}
	if !strings.Contains(updateQueries[0], "columns=password%2Cpassword_type") {
		t.Fatalf("update columns query = %q", updateQueries[0])
	}
	if updateBodies[0]["password"] != user.PasswordHash || updateBodies[0]["passwordType"] != "bcrypt" {
		t.Fatalf("unexpected update body: %#v", updateBodies[0])
	}
}

func TestEnsureUserRejectsIDConflict(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/api/login":
			_, _ = w.Write([]byte(`{"status":"ok"}`))
		case "/api/get-user":
			_, _ = w.Write([]byte(`{"status":"ok","data":{"id":"someone-else","owner":"wenmo","name":"taken"}}`))
		default:
			t.Fatalf("unexpected request %s", r.URL.Path)
		}
	}))
	defer server.Close()
	client := New(Config{APIURL: server.URL, Org: "wenmo", App: "app-wenmo", Username: "wenmo_sync", Password: "pass"})
	err := client.EnsureUser(context.Background(), User{ID: "wenmo-1", Name: "taken", PasswordHash: "hash"})
	if err == nil || !strings.Contains(err.Error(), "其他用户 ID") {
		t.Fatalf("conflict error = %v", err)
	}
}
