package mailer

import (
	"crypto/tls"
	"fmt"
	"mime"
	"net/smtp"
	"strings"
)

type Config struct {
	Host, Username, Password, From, BaseURL string
	Port                                    int
	TLS                                     bool
}

type Mailer struct{ cfg Config }

func New(cfg Config) *Mailer { return &Mailer{cfg: cfg} }

func (m *Mailer) Configured() bool {
	return strings.TrimSpace(m.cfg.Host) != "" && strings.TrimSpace(m.cfg.From) != ""
}

func (m *Mailer) ResetLink(token string) string {
	base := strings.TrimRight(m.cfg.BaseURL, "/")
	if base == "" {
		base = "http://localhost:8088"
	}
	return fmt.Sprintf("%s/reset-password?token=%s", base, token)
}

func (m *Mailer) VerifyLink(token string) string {
	base := strings.TrimRight(m.cfg.BaseURL, "/")
	if base == "" {
		base = "http://localhost:8088"
	}
	return fmt.Sprintf("%s/verify-email?token=%s", base, token)
}

func (m *Mailer) SendPasswordReset(to, link string) error {
	subject := mime.QEncoding.Encode("UTF-8", "语文大比拼 · 重置密码")
	body := "你好，\r\n\r\n有人申请重置你的语文大比拼密码。30 分钟内有效：\r\n" +
		link + "\r\n\r\n如果不是你本人操作，请忽略这封邮件。\r\n"
	return m.send(to, subject, body)
}

func (m *Mailer) SendEmailVerify(to, code, link string) error {
	subject := mime.QEncoding.Encode("UTF-8", "语文大比拼 · 验证邮箱")
	body := "你好，\r\n\r\n你的邮箱验证码是：" + code + "\r\n\r\n" +
		"也可以直接点击下面的链接完成验证（30 分钟内有效）：\r\n" + link +
		"\r\n\r\n如果这不是你本人操作，请忽略这封邮件。\r\n"
	return m.send(to, subject, body)
}

func (m *Mailer) send(to, subject, body string) error {
	if !m.Configured() {
		return fmt.Errorf("SMTP 未配置")
	}
	msg := "From: " + m.cfg.From + "\r\nTo: " + to + "\r\nSubject: " + subject +
		"\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n" + body
	addr := fmt.Sprintf("%s:%d", m.cfg.Host, m.cfg.Port)
	var auth smtp.Auth
	if m.cfg.Username != "" {
		auth = smtp.PlainAuth("", m.cfg.Username, m.cfg.Password, m.cfg.Host)
	}
	// 465 是隐式 TLS（网易 163 常用），587 是 STARTTLS。
	if m.cfg.TLS || m.cfg.Port == 465 {
		return m.sendImplicitTLS(addr, auth, to, []byte(msg))
	}
	return smtp.SendMail(addr, auth, m.cfg.From, []string{to}, []byte(msg))
}

func (m *Mailer) sendImplicitTLS(addr string, auth smtp.Auth, to string, msg []byte) error {
	conn, err := tls.Dial("tcp", addr, &tls.Config{
		ServerName: m.cfg.Host,
		MinVersion: tls.VersionTLS12,
	})
	if err != nil {
		return err
	}
	defer conn.Close()
	client, err := smtp.NewClient(conn, m.cfg.Host)
	if err != nil {
		return err
	}
	defer client.Close()
	if auth != nil {
		if ok, _ := client.Extension("AUTH"); ok {
			if err := client.Auth(auth); err != nil {
				return err
			}
		}
	}
	if err := client.Mail(m.cfg.From); err != nil {
		return err
	}
	if err := client.Rcpt(to); err != nil {
		return err
	}
	w, err := client.Data()
	if err != nil {
		return err
	}
	if _, err := w.Write(msg); err != nil {
		return err
	}
	if err := w.Close(); err != nil {
		return err
	}
	return client.Quit()
}
