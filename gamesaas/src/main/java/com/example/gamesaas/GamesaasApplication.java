package com.example.gamesaas;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
// label attached to main class to give spring boot instructions for
// read the settings from application.yaml
// Automatically spin up HikariCP, PostgreSQL JDBC, JPA
// scan entire com.exmaple.gamesaas for classes
public class GamesaasApplication
{

	public static void main(String[] args)
	{
		SpringApplication.run(GamesaasApplication.class, args);
		//builds the sprint application context, an active container to act as the hub for diff services
	}

}
