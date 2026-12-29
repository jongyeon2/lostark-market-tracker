-- 원자적 토큰 버킷 소비 + 지연 충전(D-03) + 다음 수집 몫 남기기와 429 잠금(architecture-v2.md D5).
-- 읽기·충전·판단·차감·쓰기를 왕복 한 번에 처리하므로 동시 호출자가 같은 토큰을 두 번 쓸 수 없다
-- (소비와 충전이 원자적이라 Java 쪽 경합이 없다).
--
-- KEYS[1] = 버킷 해시 키        (전역 단일 버킷, API 키 하나, D-03)
-- ARGV[1] = now_ms              (테스트가 결정적이도록 Java에서 시계를 주입)
-- ARGV[2] = capacity            (최대 토큰 수)
-- ARGV[3] = refill_per_sec      (초당 충전되는 토큰 수)
-- ARGV[4] = keep_reserve        (1이면 다음 수집 몫을 남기고, 0이면 남은 토큰을 모두 쓸 수 있다)
-- 토큰 하나를 쓰면 1, 거절되면 0을 반환한다.
--
-- 해시 필드: tokens, last_refill_ms          버킷 상태
--            closed_until_ms                 429를 받아 모든 호출을 멈춘 시각의 끝
--            reserve_calls, reserve_at_ms    다음 수집이 쓸 호출 수와 그 시각(worker가 수집을 마칠 때 적는다)
--
-- 주의: Redis는 redis.call에 넘긴 Lua 숫자를 정수로 바꾼다(토큰의 소수 부분이 잘린다). 토큰은 소수 단위로
-- 쌓이므로, 호출 사이에 소수 값을 보존하려고 tostring()으로 저장한다.

local key = KEYS[1]
local now = tonumber(ARGV[1])
local capacity = tonumber(ARGV[2])
local refillPerSec = tonumber(ARGV[3])
local keepReserve = ARGV[4] == '1'

local data = redis.call('HMGET', key,
  'tokens', 'last_refill_ms', 'closed_until_ms', 'reserve_calls', 'reserve_at_ms')
local tokens = tonumber(data[1])
local lastRefill = tonumber(data[2])
local closedUntil = tonumber(data[3]) or 0
local reserveCalls = tonumber(data[4]) or 0
local reserveAt = tonumber(data[5]) or 0

if tokens == nil or lastRefill == nil then
  -- 최초 접근: 버킷은 가득 찬 상태로 시작한다.
  tokens = capacity
  lastRefill = now
end

local elapsed = now - lastRefill
if elapsed < 0 then elapsed = 0 end
tokens = math.min(capacity, tokens + (elapsed * refillPerSec / 1000.0))
lastRefill = now

-- 남길 몫 = 다음 수집이 쓸 호출 수 - 그때까지 저절로 채워질 토큰. 수집이 멀면 0이고, 수집 시각에는 전부가 된다.
-- 시각이 지났으면(수집 중이거나 수집이 늦어짐) 전부 남긴다.
local reserve = 0
if keepReserve then
  local secondsLeft = math.max(0, reserveAt - now) / 1000.0
  reserve = math.max(0, reserveCalls - secondsLeft * refillPerSec)
end

local acquired = 0
if now >= closedUntil and tokens >= reserve + 1 then
  tokens = tokens - 1
  acquired = 1
end

redis.call('HMSET', key, 'tokens', tostring(tokens), 'last_refill_ms', tostring(lastRefill))
-- 쓰이지 않는 버킷이 남지 않도록 키 수명을 제한한다. 접근할 때마다 갱신된다.
redis.call('PEXPIRE', key, 3600000)
return acquired
