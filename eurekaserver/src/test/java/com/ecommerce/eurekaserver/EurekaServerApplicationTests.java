package com.ecommerce.eurekaserver;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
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
    @Autowired TestRestTemplate http;
    @LocalServerPort int port;

    @Test void contextLoads() {
        assertTrue(port > 0);
    }

    @Test void isolatedRegistryRespondsOverLoopback() {
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        var response = http.exchange("http://127.0.0.1:" + port + "/eureka/apps",
                HttpMethod.GET, new HttpEntity<Void>(headers), String.class);
        assertEquals(HttpStatus.OK,response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("applications"));
    }
}
