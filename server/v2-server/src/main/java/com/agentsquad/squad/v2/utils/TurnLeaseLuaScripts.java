package com.agentsquad.squad.v2.utils;

/**
 * Turn 租约 Redis 脚本
 * <p>
 * 快路径的续租与释放按围栏原子比对，值只保存围栏标识，避免旧轮次误删新轮次租约。
 */
public final class TurnLeaseLuaScripts {
    /**
     * 围栏匹配才顺延过期时间，返回 1 表示续租成功。
     */
    public static final String HEARTBEAT = """
            if redis.call('GET', KEYS[1]) == ARGV[1] then
              return redis.call('EXPIRE', KEYS[1], ARGV[2])
            end
            return 0
            """;

    /**
     * 围栏匹配才删除快路径键，返回 1 表示删除成功。
     */
    public static final String RELEASE = """
            if redis.call('GET', KEYS[1]) == ARGV[1] then
              return redis.call('DEL', KEYS[1])
            end
            return 0
            """;

    private TurnLeaseLuaScripts() {
    }
}
