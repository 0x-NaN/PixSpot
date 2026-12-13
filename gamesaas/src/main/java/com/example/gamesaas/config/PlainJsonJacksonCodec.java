package com.example.gamesaas.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.redisson.codec.JsonJacksonCodec;

// Redisson's JsonJacksonCodec always turns on "@class" type info. For a final record
// (PlayerState) the encoder omits @class but the Object decoder then demands it, which
// blows up on read. Disabling type inclusion gives plain, readable JSON in Redis; the
// DTO/record is small and reconstructed by SocketDtos.toPlayerState(...).
public class PlainJsonJacksonCodec extends JsonJacksonCodec
{
    @Override
    protected void initTypeInclusion(ObjectMapper objectMapper)
    {
        // intentionally no @class type metadata
    }
}
