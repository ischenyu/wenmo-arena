package migrations

import "embed"

// FS 内嵌所有数据库迁移文件，服务端以二进制方式发布时无需额外携带 SQL 文件。
//
//go:embed *.sql
var FS embed.FS
