package auth

import (
	"crypto/rand"
	"encoding/hex"
	"errors"
	"fmt"
	"regexp"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/golang-jwt/jwt/v5"
	"golang.org/x/crypto/bcrypt"
)

var usernamePattern = regexp.MustCompile(`^[a-zA-Z0-9_]{3,24}$`)

// Claims 同时用于访问令牌和短时 WebSocket 票据。
type Claims struct {
	UserID   int64  `json:"uid"`
	Username string `json:"username"`
	Role     string `json:"role"`
	Purpose  string `json:"purpose"`
	jwt.RegisteredClaims
}

type Service struct {
	secret      []byte
	tokenTTL    time.Duration
	wsTicketTTL time.Duration
}

func New(secret string, tokenTTL, wsTicketTTL time.Duration) *Service {
	return &Service{secret: []byte(secret), tokenTTL: tokenTTL, wsTicketTTL: wsTicketTTL}
}

func (s *Service) TokenTTL() time.Duration { return s.tokenTTL }

func (s *Service) IssueAccessToken(userID int64, username, role string) (string, time.Time, error) {
	now := time.Now()
	exp := now.Add(s.tokenTTL)
	claims := Claims{
		UserID:   userID,
		Username: username,
		Role:     role,
		Purpose:  "access",
		RegisteredClaims: jwt.RegisteredClaims{
			Subject:   fmt.Sprintf("%d", userID),
			Issuer:    "wenmo-arena",
			IssuedAt:  jwt.NewNumericDate(now),
			ExpiresAt: jwt.NewNumericDate(exp),
		},
	}
	token, err := jwt.NewWithClaims(jwt.SigningMethodHS256, claims).SignedString(s.secret)
	return token, exp, err
}

func (s *Service) IssueWSTicket(userID int64, username, role string) (string, time.Time, error) {
	now := time.Now()
	exp := now.Add(s.wsTicketTTL)
	claims := Claims{
		UserID:   userID,
		Username: username,
		Role:     role,
		Purpose:  "ws",
		RegisteredClaims: jwt.RegisteredClaims{
			Subject:   fmt.Sprintf("%d", userID),
			Issuer:    "wenmo-arena",
			IssuedAt:  jwt.NewNumericDate(now),
			ExpiresAt: jwt.NewNumericDate(exp),
		},
	}
	token, err := jwt.NewWithClaims(jwt.SigningMethodHS256, claims).SignedString(s.secret)
	return token, exp, err
}

func (s *Service) ParseAccessToken(raw string) (*Claims, error) {
	return s.parse(raw, "access")
}

func (s *Service) ParseWSTicket(raw string) (*Claims, error) {
	return s.parse(raw, "ws")
}

func (s *Service) parse(raw, purpose string) (*Claims, error) {
	claims := &Claims{}
	token, err := jwt.ParseWithClaims(raw, claims, func(t *jwt.Token) (any, error) {
		if t.Method.Alg() != jwt.SigningMethodHS256.Alg() {
			return nil, errors.New("不支持的签名算法")
		}
		return s.secret, nil
	}, jwt.WithIssuer("wenmo-arena"), jwt.WithExpirationRequired())
	if err != nil {
		return nil, err
	}
	if !token.Valid || claims.Purpose != purpose {
		return nil, errors.New("令牌无效")
	}
	return claims, nil
}

func HashPassword(password string) (string, error) {
	hash, err := bcrypt.GenerateFromPassword([]byte(password), bcrypt.DefaultCost)
	return string(hash), err
}

func CheckPassword(hash, password string) bool {
	return bcrypt.CompareHashAndPassword([]byte(hash), []byte(password)) == nil
}

var dummyPasswordHash, _ = bcrypt.GenerateFromPassword([]byte("wenmo-dummy-password"), bcrypt.DefaultCost)

// DummyPasswordCheck 用于账号不存在时消耗近似的时间，降低用户名枚举风险。
func DummyPasswordCheck(password string) {
	_ = bcrypt.CompareHashAndPassword(dummyPasswordHash, []byte(password))
}

func NormalizeUsername(username string) string {
	return strings.ToLower(strings.TrimSpace(username))
}

func ValidateUsername(username string) error {
	if !usernamePattern.MatchString(username) {
		return errors.New("用户名需为 3-24 位字母、数字或下划线")
	}
	return nil
}

func ValidatePassword(password string) error {
	if len(password) < 8 || len(password) > 72 {
		return errors.New("密码长度需为 8-72 个字符")
	}
	return nil
}

func ValidateNickname(nickname string) error {
	n := utf8.RuneCountInString(strings.TrimSpace(nickname))
	if n < 2 || n > 24 {
		return errors.New("昵称长度需为 2-24 个字符")
	}
	return nil
}

func RandomToken(bytes int) string {
	buf := make([]byte, bytes)
	if _, err := rand.Read(buf); err != nil {
		return fmt.Sprintf("%d", time.Now().UnixNano())
	}
	return hex.EncodeToString(buf)
}
