package com.example.gamesaas.service;

import com.example.gamesaas.repository.RoomMemberRepository;
import com.example.gamesaas.repository.RoomRepository;
import com.example.gamesaas.repository.UserRepository;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.redisson.api.Node;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.net.InetAddress;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class TelemetryService
{
    private final AtomicLong activeSockets=new AtomicLong();
    private final AtomicLong totalMoveFrames=new AtomicLong();
    private final AtomicLong totalChatFrames=new AtomicLong();
    private final AtomicLong droppedMoveFrames=new AtomicLong();
    private final AtomicLong droppedChatFrames=new AtomicLong();

    private final RedissonClient redissonClient;
    private final UserRepository userRepository;
    private final RoomRepository roomRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final DataSource dataSource;
    private final String environment;
    private final String instanceId;

    public TelemetryService(
            RedissonClient redissonClient,
            UserRepository userRepository,
            RoomRepository roomRepository,
            RoomMemberRepository roomMemberRepository,
            DataSource dataSource,
            @Value("${app.env:local}") String environment
    )
    {
        this.redissonClient=redissonClient;
        this.userRepository=userRepository;
        this.roomRepository=roomRepository;
        this.roomMemberRepository=roomMemberRepository;
        this.dataSource=dataSource;
        this.environment=environment;
        this.instanceId=resolveInstanceId();
    }

    private String resolveInstanceId()
    {
        String renderId=System.getenv("RENDER_INSTANCE_ID");
        if (renderId!=null && !renderId.isBlank())
        {
            return renderId;
        }
        String host=System.getenv("HOSTNAME");
        if (host!=null && !host.isBlank())
        {
            return host;
        }
        try
        {
            return InetAddress.getLocalHost().getHostName();
        }
        catch (Exception e)
        {
            return "local";
        }
    }

    public void socketOpened()
    {
        activeSockets.incrementAndGet();
    }

    public void socketClosed()
    {
        activeSockets.decrementAndGet();
    }

    public void moveProcessed()
    {
        totalMoveFrames.incrementAndGet();
    }

    public void chatProcessed()
    {
        totalChatFrames.incrementAndGet();
    }

    public void moveDropped()
    {
        droppedMoveFrames.incrementAndGet();
    }

    public void chatDropped()
    {
        droppedChatFrames.incrementAndGet();
    }

    public TelemetrySnapshot snapshot()
    {
        long t0=System.nanoTime();
        redissonClient.getBucket("health:ping").isExists();
        double redisPingMs=Math.round(((System.nanoTime()-t0)/1_000_000.0)*100.0)/100.0;

        long activePlayers=0;
        long activeRooms=0;
        for (String key:redissonClient.getKeys().getKeysByPattern("room:*:players"))
        {
            int size=redissonClient.getMap(key).size();
            if (size>0)
            {
                activeRooms++;
                activePlayers+=size;
            }
        }

        String redisUsedMemory="unknown";
        long redisOpsPerSec=0;
        try
        {
            for (Node node:redissonClient.getNodesGroup().getNodes())
            {
                Map<String,String> mem=node.info(Node.InfoSection.MEMORY);
                if (mem!=null && mem.containsKey("used_memory_human"))
                {
                    redisUsedMemory=mem.get("used_memory_human");
                }
                Map<String,String> stats=node.info(Node.InfoSection.STATS);
                if (stats!=null && stats.containsKey("instantaneous_ops_per_sec"))
                {
                    redisOpsPerSec=Long.parseLong(stats.get("instantaneous_ops_per_sec"));
                }
                break;
            }
        }
        catch (Exception ignored)
        {}

        int hikariActive=0;
        int hikariIdle=0;
        int hikariAwaiting=0;
        if (dataSource instanceof HikariDataSource hikari)
        {
            HikariPoolMXBean mx=hikari.getHikariPoolMXBean();
            if (mx!=null)
            {
                hikariActive=mx.getActiveConnections();
                hikariIdle=mx.getIdleConnections();
                hikariAwaiting=mx.getThreadsAwaitingConnection();
            }
        }

        Runtime rt=Runtime.getRuntime();
        long heapUsedMb=(rt.totalMemory()-rt.freeMemory())/(1024*1024);
        long heapMaxMb=rt.maxMemory()/(1024*1024);

        return new TelemetrySnapshot(
                instanceId,
                environment,
                activeSockets.get(),
                activePlayers,
                activeRooms,
                totalMoveFrames.get(),
                totalChatFrames.get(),
                droppedMoveFrames.get(),
                droppedChatFrames.get(),
                userRepository.count(),
                roomRepository.count(),
                roomMemberRepository.count(),
                hikariActive,
                hikariIdle,
                hikariAwaiting,
                redisPingMs,
                redisUsedMemory,
                redisOpsPerSec,
                heapUsedMb,
                heapMaxMb
        );
    }

    public record TelemetrySnapshot(
            String instanceId,
            String environment,
            long activeSockets,
            long activePlayers,
            long activeRooms,
            long totalMoveFrames,
            long totalChatFrames,
            long droppedMoveFrames,
            long droppedChatFrames,
            long totalUsers,
            long totalRooms,
            long totalMemberships,
            int hikariActive,
            int hikariIdle,
            int hikariAwaiting,
            double redisPingMs,
            String redisUsedMemory,
            long redisOpsPerSec,
            long heapUsedMb,
            long heapMaxMb
    )
    {}
}
