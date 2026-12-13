if redis.call('EXISTS', KEYS[1]) == 0 then
    return -1
end
local field = 'student:' .. ARGV[1]
local owner = redis.call('HGET', KEYS[1], field)
if owner ~= ARGV[2] then
    return -1
end
redis.call('HDEL', KEYS[1], field)
redis.call('HINCRBY', KEYS[1], 'remaining', 1)
return 0
