-- 원자적 토큰 버킷 소비 + 지연 충전(D-03).
-- 읽기·충전·차감·쓰기를 왕복 한 번에 처리하므로 동시 호출자가 같은 토큰을 두 번 쓸 수 없다
-- (소비와 충전이 원자적이라 Java 쪽 경합이 없다).
--
-- KEYS[1] = 버킷 해시 키        (전역 단일 버킷, API 키 하나, D-03)
-- ARGV[1] = now_ms              (테스트가 결정적이도록 Java에서 시계를 주입)
-- ARGV[2] = capacity            (최대 토큰 수)
-- ARGV[3] = refill_per_sec      (초당 충전되는 토큰 수)
-- ARGV[4] = requested           (이번 호출에서 소비할 토큰 수)
-- 허용되면 1, 제한되면 0을 반환한다.
--
-- 주의: Redis는 redis.call에 넘긴 Lua 숫자를 정수로 바꾼다(토큰의 소수 부분이 잘린다). 토큰은 소수 단위로
-- 쌓이므로, 호출 사이에 소수 값을 보존하려고 tostring()으로 저장한다.

local key = KEYS[1]
local now = tonumber(ARGV[1])
local capacity = tonumber(ARGV[2])
local refillPerSec = tonumber(ARGV[3])
local requested = tonumber(ARGV[4])

local data = redis.call('HMGET', key, 'tokens', 'last_refill_ms')
local tokens = tonumber(data[1])
local lastRefill = tonumber(data[2])

if tokens == nil or lastRefill == nil then
  -- 최초 접근: 버킷은 가득 찬 상태로 시작한다.
  tokens = capacity
  lastRefill = now
end

local elapsed = now - lastRefill
if elapsed < 0 then elapsed = 0 end
tokens = math.min(capacity, tokens + (elapsed * refillPerSec / 1000.0))
lastRefill = now

local acquired = 0
if tokens >= requested then
  tokens = tokens - requested
  acquired = 1
end

redis.call('HMSET', key, 'tokens', tostring(tokens), 'last_refill_ms', tostring(lastRefill))
-- 쓰이지 않는 버킷이 남지 않도록 키 수명을 제한한다. 접근할 때마다 갱신된다.
redis.call('PEXPIRE', key, 3600000)
return acquired
