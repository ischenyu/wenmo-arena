# 部署样例

- `nginx.conf`：TLS + WebSocket 反向代理样例。替换域名与证书路径，并设置 `TRUSTED_PROXIES=127.0.0.1`。
- `wenmo-arena.service`：systemd 单元样例。按 README/Makefile 构建后复制到 `/etc/systemd/system/`。

```bash
sudo cp deploy/wenmo-arena.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now wenmo-arena
```

完整说明见 [../docs/DEPLOYMENT.md](../docs/DEPLOYMENT.md)。
