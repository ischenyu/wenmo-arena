# 部署样例

- `nginx.conf`：TLS + WebSocket 反向代理样例。替换域名与证书路径，并设置 `TRUSTED_PROXIES=127.0.0.1`。
- `wenmo-arena.service`：systemd 单元样例（x86_64 / `/opt/wenmo-arena` / `:8080`）。

## x86_64 Linux 构建

```bash
make build-linux-amd64
# 产物：bin/wenmo-arena-linux-amd64
```

## 服务器部署

```bash
sudo useradd --system --home-dir /opt/wenmo-arena --shell /usr/sbin/nologin wenmo
sudo install -d -o wenmo -g wenmo -m 755 /opt/wenmo-arena
sudo install -o root -g root -m 755 bin/wenmo-arena-linux-amd64 /opt/wenmo-arena/wenmo-arena
sudo cp deploy/wenmo-arena.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now wenmo-arena
```

`/opt/wenmo-arena/.env` 至少包含：

```env
APP_ENV=production
SERVER_ADDR=:8080
DATABASE_URL=postgresql://user:password@127.0.0.1:5432/game?sslmode=disable
JWT_SECRET=<64位随机字符串>
ADMIN_USERNAME=admin
ADMIN_PASSWORD=<强密码>
ALLOWED_ORIGINS=http://<公网IP>:8080
APP_BASE_URL=http://<公网IP>:8080
```

数据库可使用 [backup/latest.sql](../backup/latest.sql) 初始化。健康检查：

```bash
curl http://127.0.0.1:8080/api/health
```

完整说明见 [../docs/DEPLOYMENT.md](../docs/DEPLOYMENT.md)。
