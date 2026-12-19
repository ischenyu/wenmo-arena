// Package metrics exposes Prometheus scrape data and HTTP/WebSocket counters.
package metrics

import (
	"context"
	"net/http"
	"strconv"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/prometheus/client_golang/prometheus"
	"github.com/prometheus/client_golang/prometheus/promhttp"

	"wenmo-arena/internal/store"
)

type Metrics struct {
	Registry *prometheus.Registry

	httpRequests *prometheus.CounterVec
	httpDuration *prometheus.HistogramVec
	wsMessages   *prometheus.CounterVec
}

func New(st *store.Store, online func() int) *Metrics {
	m := &Metrics{
		Registry: prometheus.NewRegistry(),
		httpRequests: prometheus.NewCounterVec(prometheus.CounterOpts{
			Name: "wenmo_http_requests_total", Help: "HTTP requests by method, route and status.",
		}, []string{"method", "route", "status"}),
		httpDuration: prometheus.NewHistogramVec(prometheus.HistogramOpts{
			Name: "wenmo_http_request_duration_seconds", Help: "HTTP request duration.",
			Buckets: prometheus.DefBuckets,
		}, []string{"method", "route"}),
		wsMessages: prometheus.NewCounterVec(prometheus.CounterOpts{
			Name: "wenmo_ws_messages_total", Help: "WebSocket messages by type.",
		}, []string{"type"}),
	}
	m.Registry.MustRegister(m.httpRequests, m.httpDuration, m.wsMessages)
	m.Registry.MustRegister(prometheus.NewGoCollector(), prometheus.NewProcessCollector(prometheus.ProcessCollectorOpts{}))
	m.Registry.MustRegister(prometheus.NewGaugeFunc(prometheus.GaugeOpts{
		Name: "wenmo_ws_online", Help: "Current authenticated WebSocket connections.",
	}, func() float64 { return float64(online()) }))
	if st != nil {
		registerDBMetrics(m.Registry, st)
		m.Registry.MustRegister(&activityCollector{store: st})
	}
	return m
}

func registerDBMetrics(reg *prometheus.Registry, st *store.Store) {
	meta := func() map[string]int64 {
		ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
		defer cancel()
		value, err := st.Meta(ctx)
		if err != nil {
			return map[string]int64{}
		}
		return value
	}
	for _, key := range []string{"works", "questions", "players", "matches"} {
		k := key
		reg.MustRegister(prometheus.NewGaugeFunc(prometheus.GaugeOpts{
			Name: "wenmo_db_" + k, Help: "Current " + k + " count.",
		}, func() float64 { return float64(meta()[k]) }))
	}
}

// GinMiddleware records method/path/status and latency using the route pattern.
func (m *Metrics) GinMiddleware() gin.HandlerFunc {
	return func(c *gin.Context) {
		start := time.Now()
		c.Next()
		route := c.FullPath()
		if route == "" {
			route = "unmatched"
		}
		m.httpRequests.WithLabelValues(c.Request.Method, route, strconv.Itoa(c.Writer.Status())).Inc()
		m.httpDuration.WithLabelValues(c.Request.Method, route).Observe(time.Since(start).Seconds())
	}
}

func (m *Metrics) WSMessage(msgType string) {
	if m != nil {
		m.wsMessages.WithLabelValues(msgType).Inc()
	}
}

func (m *Metrics) Handler() http.Handler {
	return promhttp.HandlerFor(m.Registry, promhttp.HandlerOpts{})
}

type activityCollector struct{ store *store.Store }

var (
	eventsDesc  = prometheus.NewDesc("wenmo_activity_events_total", "Player behavior events.", []string{"event_type"}, nil)
	modesDesc   = prometheus.NewDesc("wenmo_activity_events_by_mode_total", "Player behavior events by mode.", []string{"mode"}, nil)
	totalDesc   = prometheus.NewDesc("wenmo_activity_total_events", "Total player behavior events.", nil, nil)
	todayDesc   = prometheus.NewDesc("wenmo_activity_today_events", "Player events since local midnight.", nil, nil)
	usersDesc   = prometheus.NewDesc("wenmo_activity_active_users", "Distinct users with recorded behavior.", nil, nil)
	answersDesc = prometheus.NewDesc("wenmo_activity_answers_total", "Answer events.", nil, nil)
	correctDesc = prometheus.NewDesc("wenmo_activity_correct_answers_total", "Correct answer events.", nil, nil)
	pointsDesc  = prometheus.NewDesc("wenmo_activity_points_total", "Points from recorded answer events.", nil, nil)
)

func (c *activityCollector) Describe(ch chan<- *prometheus.Desc) {
	ch <- eventsDesc
	ch <- modesDesc
	ch <- totalDesc
	ch <- todayDesc
	ch <- usersDesc
	ch <- answersDesc
	ch <- correctDesc
	ch <- pointsDesc
}

func (c *activityCollector) Collect(ch chan<- prometheus.Metric) {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	overview, err := c.store.ActivityOverview(ctx)
	if err != nil {
		return
	}
	for key, value := range overview.EventsByType {
		ch <- prometheus.MustNewConstMetric(eventsDesc, prometheus.CounterValue, float64(value), key)
	}
	for key, value := range overview.EventsByMode {
		ch <- prometheus.MustNewConstMetric(modesDesc, prometheus.CounterValue, float64(value), key)
	}
	for desc, value := range map[*prometheus.Desc]int64{
		totalDesc: overview.TotalEvents, todayDesc: overview.TodayEvents,
		usersDesc: overview.ActiveUsers, answersDesc: overview.TotalAnswers,
		correctDesc: overview.CorrectAnswers, pointsDesc: overview.TotalPoints,
	} {
		ch <- prometheus.MustNewConstMetric(desc, prometheus.GaugeValue, float64(value))
	}
}
