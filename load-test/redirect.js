import http from 'k6/http'
import { check } from 'k6'
import { Gauge, Trend } from 'k6/metrics'

const baseUrl = (__ENV.K6_BASE_URL || 'http://localhost:8080').replace(/\/+$/, '')
const hitLatency = new Trend('redirect_hit_duration', true)
const missLatency = new Trend('redirect_miss_duration', true)
const cacheHitRatio = new Gauge('cache_hit_ratio')

export const options = {
  scenarios: {
    cached_redirects: {
      executor: 'ramping-arrival-rate',
      exec: 'cachedRedirect',
      startRate: 19,
      timeUnit: '1s',
      preAllocatedVUs: 50,
      maxVUs: 500,
      stages: [
        { duration: '30s', target: 57 },
        { duration: '30s', target: 95 },
        { duration: '30s', target: 190 },
        { duration: '60s', target: 190 },
      ],
    },
    cache_misses: {
      executor: 'ramping-arrival-rate',
      exec: 'cacheMiss',
      startRate: 1,
      timeUnit: '1s',
      preAllocatedVUs: 10,
      maxVUs: 100,
      stages: [
        { duration: '30s', target: 3 },
        { duration: '30s', target: 5 },
        { duration: '30s', target: 10 },
        { duration: '60s', target: 10 },
      ],
    },
  },
  thresholds: {
    checks: ['rate>0.99'],
    redirect_hit_duration: ['p(95)<30'],
    redirect_miss_duration: ['p(95)<120'],
    cache_hit_ratio: ['value>0.9'],
  },
}

export function setup() {
  if (!__ENV.K6_EMAIL || !__ENV.K6_PASSWORD) {
    throw new Error('Set K6_EMAIL and K6_PASSWORD to a local Linkly test account.')
  }

  const login = http.post(
    `${baseUrl}/auth/login`,
    JSON.stringify({ email: __ENV.K6_EMAIL, password: __ENV.K6_PASSWORD }),
    { headers: { 'Content-Type': 'application/json' } },
  )
  if (!check(login, { 'load-test account can sign in': (response) => response.status === 200 })) {
    throw new Error(`Load-test login failed with HTTP ${login.status}.`)
  }

  const accessToken = login.json('accessToken')
  const created = http.post(
    `${baseUrl}/api/links`,
    JSON.stringify({ longUrl: 'https://8.8.8.8/' }),
    {
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': 'application/json',
      },
    },
  )
  if (!check(created, { 'load-test link is created': (response) => response.status === 201 })) {
    throw new Error(`Load-test link creation failed with HTTP ${created.status}.`)
  }

  const code = created.json('code')
  const warmup = http.get(`${baseUrl}/${code}`, { redirects: 0 })
  if (warmup.status !== 302) {
    throw new Error(`Could not warm the load-test link cache (HTTP ${warmup.status}).`)
  }

  const baseline = readCacheCounters()
  return {
    accessToken,
    code,
    baselineHits: baseline.hits,
    baselineMisses: baseline.misses,
  }
}

export function cachedRedirect(data) {
  const response = http.get(`${baseUrl}/${data.code}`, {
    redirects: 0,
    tags: { redirect_type: 'cache_hit' },
  })
  hitLatency.add(response.timings.duration)
  check(response, { 'cached redirect returns 302': (result) => result.status === 302 })
}

export function cacheMiss() {
  const missingCode = `m8-missing-${__VU}-${__ITER}`
  const response = http.get(`${baseUrl}/${missingCode}`, {
    redirects: 0,
    responseCallback: http.expectedStatuses(404),
    tags: { redirect_type: 'cache_miss' },
  })
  missLatency.add(response.timings.duration)
  check(response, { 'uncached redirect returns 404': (result) => result.status === 404 })
}

export function teardown(data) {
  const counters = readCacheCounters()
  const hits = counters.hits - data.baselineHits
  const misses = counters.misses - data.baselineMisses
  const ratio = hits + misses === 0 ? 0 : hits / (hits + misses)
  cacheHitRatio.add(ratio)
  console.log(`cache_hit_ratio=${(ratio * 100).toFixed(2)}% cache_hits=${hits} cache_misses=${misses}`)

  const deleted = http.del(`${baseUrl}/api/links/${data.code}`, null, {
    headers: { Authorization: `Bearer ${data.accessToken}` },
  })
  check(deleted, { 'load-test link is cleaned up': (response) => response.status === 204 })
}

function readCacheCounters() {
  const response = http.get(`${baseUrl}/actuator/prometheus`)
  if (response.status !== 200) {
    throw new Error(`Could not read Prometheus metrics (HTTP ${response.status}).`)
  }
  const body = response.body
  return {
    hits: sampleValue(body, 'cache_hit_total{level="l1"}')
      + sampleValue(body, 'cache_hit_total{level="l2"}'),
    misses: sampleValue(body, 'cache_miss_total'),
  }
}

function sampleValue(body, metric) {
  const line = body.split(/\r?\n/).find((sample) => sample.startsWith(`${metric} `))
  return line ? Number(line.trim().split(/\s+/).pop()) : 0
}
