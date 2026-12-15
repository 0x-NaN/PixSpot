package com.example.gamesaas.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.URI;
import java.net.URISyntaxException;

// Q: why core redisson instead of the Spring Boot starter? The starter's auto-config
// targets older Boot versions; wiring the client ourselves keeps Boot 4.2 happy.
@Configuration
public class RedisConfig
{
    @Bean(destroyMethod="shutdown")
    public RedissonClient redissonClient(@Value("${app.redis.uri}") String redisUri)
    {
        Config config=new Config();
        // JSON codec so PlayerState shows up as readable JSON in Redis (and stays portable).
        config.setCodec(new PlainJsonJacksonCodec());
        URI uri;
        try
        {
            uri=new URI(redisUri);
        }
        catch (URISyntaxException e)
        {
            throw new IllegalArgumentException("APP_REDIS_URI is invalid");
        }
        if (!("redis".equals(uri.getScheme()) || "rediss".equals(uri.getScheme())) || uri.getHost()==null || uri.getPort()<1
                || uri.getQuery()!=null || uri.getFragment()!=null || !uri.getPath().matches("/?[0-9]*"))
        {
            throw new IllegalArgumentException("APP_REDIS_URI must be a redis:// or rediss:// host:port URI");
        }
        var server=config.useSingleServer()
                .setAddress(uri.getScheme()+"://"+uri.getHost()+":"+uri.getPort())
                // Keep idle footprint minimal for Upstash free-tier command quotas.
                .setConnectionPoolSize(6)
                .setConnectionMinimumIdleSize(1)
                .setSubscriptionConnectionPoolSize(4)
                .setSubscriptionConnectionMinimumIdleSize(1)
                .setIdleConnectionTimeout(60_000)
                .setPingConnectionInterval(0);
        if (uri.getPath().length()>1) server.setDatabase(Integer.parseInt(uri.getPath().substring(1)));
        if (uri.getRawUserInfo()!=null)
        {
            // Split before decoding so an encoded colon can be part of either credential.
            String[] credentials=uri.getRawUserInfo().split(":", 2);
            String password=decodeCredential(credentials[credentials.length-1]);
            if (credentials.length==2 && !credentials[0].isEmpty()) server.setUsername(decodeCredential(credentials[0]));
            server.setPassword(password);
        }
        return Redisson.create(config);
    }

    private static String decodeCredential(String value)
    {
        return java.net.URLDecoder.decode(value.replace("+", "%2B"), java.nio.charset.StandardCharsets.UTF_8);
    }
}