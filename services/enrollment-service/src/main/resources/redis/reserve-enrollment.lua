local remaining = tonumber(redis.call('HGET', KEYS[1], 'remaining'))
local cached_version = redis.call('HGET', KEYS[1], 'offering_version')
local version = ARGV[5]
local capacity = tonumber(ARGV[4])

if not remaining or not cached_version then
    -- Legacy hashes have no capacity baseline. Keep their reservation markers.
    remaining = tonumber(ARGV[1])
    if not remaining or remaining < 0 then
        return -3
    end
    redis.call('HSET', KEYS[1], 'remaining', remaining, 'capacity', capacity, 'offering_version', version)
elseif #version > #cached_version or (#version == #cached_version and version > cached_version) then
    -- Apply only the capacity delta, preserving the effect of in-flight reservations.
    local previous_capacity = tonumber(redis.call('HGET', KEYS[1], 'capacity'))
    remaining = redis.call('HINCRBY', KEYS[1], 'remaining', capacity - previous_capacity)
    redis.call('HSET', KEYS[1], 'capacity', capacity, 'offering_version', version)
end

local student_field = 'student:' .. ARGV[2]
local owner = redis.call('HGET', KEYS[1], student_field)
if owner == ARGV[3] then
    return 0
end
if owner then
    return -1
end

if remaining <= 0 or tonumber(ARGV[1]) <= 0 then
    return -2
end

remaining = redis.call('HINCRBY', KEYS[1], 'remaining', -1)
redis.call('HSET', KEYS[1], student_field, ARGV[3])
return remaining
