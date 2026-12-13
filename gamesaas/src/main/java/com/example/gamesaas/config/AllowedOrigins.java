package com.example.gamesaas.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

@Component
public class AllowedOrigins
{
    private final List<String> values;

    public AllowedOrigins(@Value("${app.allowed-origins}") String configured, Environment env)
    {
        values=Arrays.stream(configured.split(",", -1)).map(String::trim).distinct().toList();
        for (String value:values)
        {
            URI origin;
            try { origin=URI.create(value); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException("Invalid APP_ALLOWED_ORIGINS entry"); }
            boolean https="https".equals(origin.getScheme());
            if ((!https && (env.matchesProfiles("prod") || !"http".equals(origin.getScheme())))
                    || origin.getHost()==null || origin.getUserInfo()!=null || !origin.getPath().isEmpty()
                    || origin.getQuery()!=null || origin.getFragment()!=null)
            {
                throw new IllegalArgumentException("APP_ALLOWED_ORIGINS must list exact origins (HTTPS in prod), without paths or wildcards");
            }
        }
    }

    public List<String> values() { return values; }
}
