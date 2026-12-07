package com.ecommerce.eurekaserver;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "eureka.client.register-with-eureka=false",
        "eureka.client.fetch-registry=false",
        "eureka.client.service-url.defaultZone=http://127.0.0.1:1/eureka/",
        "eureka.server.wait-time-in-ms-when-sync-empty=0"
})
class EurekaServerApplicationTests {
    @LocalServerPort int port;

    @Test void contextLoads() {
        assertTrue(port > 0);
    }

    @Test void isolatedRegistryRespondsOverLoopback() throws Exception {
        var request = java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+port+"/eureka/apps"))
                .header("Accept","application/json").timeout(java.time.Duration.ofSeconds(10)).GET().build();
        var response = java.net.http.HttpClient.newHttpClient().send(request,java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode());
        assertTrue(response.body().contains("applications"));
    }
}
