package httpx

import (
	"strconv"

	"github.com/gin-gonic/gin"
)

func ParsePathID(c *gin.Context, name string) (int64, bool) {
	id, err := strconv.ParseInt(c.Param(name), 10, 64)
	if err != nil || id <= 0 {
		Abort(c, 400, "无效的 ID")
		return 0, false
	}
	return id, true
}

func QueryInt(raw string, fallback, min, max int) int {
	n, err := strconv.Atoi(raw)
	if err != nil {
		return fallback
	}
	if n < min {
		return min
	}
	if max > 0 && n > max {
		return max
	}
	return n
}

func PositiveInt(raw string, fallback, min, max int) int {
	return QueryInt(raw, fallback, min, max)
}

func OptionalID(raw string) (int64, bool) {
	n, err := strconv.ParseInt(raw, 10, 64)
	if err != nil || n <= 0 {
		return 0, false
	}
	return n, true
}
