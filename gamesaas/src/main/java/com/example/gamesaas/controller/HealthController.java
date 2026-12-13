package com.example.gamesaas.controller;

import com.example.gamesaas.repository.UserRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

// @RestController = @Controller + @ResponseBody. 
// It tells Spring this class handles web requests AND automatically converts 
// the return values into JSON instead of looking for an HTML template.
@RestController
// @RequestMapping at the class level sets a base URL for ALL methods inside this class.
// Every endpoint here will start with "/api".

@RequestMapping("/api") //so localhost:8080/api/health
public class HealthController
{
    // We declare the repository as 'private final'. which is a 
    // best practice for Dependency Injection to prevent accidental reassignment.
    private final UserRepository userRepository;

    // CONSTRUCTOR INJECTION: 
    // We DO NOT use @Autowired here. Modern Spring best practice is to inject 
    // dependencies via the constructor. When Spring sees this, it automatically 
    // finds the UserRepository bean it created earlier and passes it in.
    public HealthController(UserRepository userRepository)
    {
        this.userRepository = userRepository;
    }

    // @GetMapping("/health") maps HTTP GET requests for "/api/health" to this method.
    // (The "/api" comes from the class-level @RequestMapping above).
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> checkHealth()
    {
        // Call the 'count()' method we got for free from JpaRepository.
        // This executes "SELECT COUNT(*) FROM users" in Postgres.
        long count = userRepository.count();

        // ResponseEntity lets us control the HTTP response, including the status code.
        // .ok() sets the status to 200 OK.
        // Map.of() creates an immutable map that Spring automatically serializes to JSON.
        /// new maps made with every http request and after sending response get taken care of by garbage collector
        return ResponseEntity.ok(Map.of(
            "status", "UP",
            "userCount", count
        ));
    }
}

//Also we're usinf records in DTO but I need to understand what's the diff b/w regular class and records
//Also what's Jackson and why is he serializing? and serializing what??