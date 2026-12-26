package io.github.mohith027.orderflow.acceptance;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.cucumber.java.After;
import io.cucumber.java.AfterAll;
import io.cucumber.java.BeforeAll;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.github.mohith027.orderflow.OrderFlowApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

public class CheckoutSteps {
    private static final String ORDERS = "/me/orders";
    private static final String SKU = "BOOK-01";
    private static PostgreSQLContainer postgres;
    private static ServletWebServerApplicationContext application;
    private static URI api;

    private final HttpClient http = HttpClient.newHttpClient();
    private String token;
    private String orderPath;

    @BeforeAll
    public static void startApplication() {
        postgres = new PostgreSQLContainer("postgres:17");
        postgres.start();
        try {
            application = (ServletWebServerApplicationContext) new SpringApplicationBuilder(OrderFlowApplication.class)
                    .profiles("postgres")
                    .run("--server.address=127.0.0.1", "--server.port=0",
                            "--spring.datasource.url=" + postgres.getJdbcUrl(),
                            "--spring.datasource.username=" + postgres.getUsername(),
                            "--spring.datasource.password=" + postgres.getPassword(),
                            "--orderflow.events.enabled=false", "--orderflow.cart-cache.enabled=false",
                            "--orderflow.expiry.enabled=false");
            api = URI.create("http://127.0.0.1:" + application.getWebServer().getPort() + "/api/v1");
        } catch (RuntimeException e) {
            stopApplication();
            throw e;
        }
    }

    @AfterAll
    public static void stopApplication() {
        try {
            if (application != null) application.close();
        } finally {
            if (postgres != null) postgres.close();
        }
    }

    @After
    public void closeClient() {
        http.close();
    }

    @Given("a customer with an order for two notebooks")
    public void placeOrder() throws Exception {
        database().update("update inventory set on_hand=25 where sku=?", SKU);
        token = register();
        var address = send("POST", "/me/addresses", token, """
                {"recipient":"Synthetic Customer","street":"1 Example Lane",
                 "city":"Demo City","region":"Demo","pin":"500001"}
                """, 201);
        String addressId = JsonPath.read(address, "$.id");
        send("PUT", "/me/cart", token, """
                {"version":0,"items":[{"sku":"BOOK-01","quantity":2,"expectedUnitPricePaise":12500}]}
                """, 200);
        String order = send("POST", ORDERS, token, """
                {"idempotencyKey":"%s","cartVersion":1,"addressId":"%s"}
                """.formatted(UUID.randomUUID(), addressId), 200);
        orderPath = ORDERS + "/" + JsonPath.<String>read(order, "$.id");
    }

    @When("the simulated payment times out")
    public void timeOut() throws Exception {
        String result = send("PUT", orderPath + "/payment", token, "{\"outcome\":\"TIMEOUT\"}", 200);
        assertThat(JsonPath.<String>read(result, "$.paymentState")).isEqualTo("PENDING");
        assertThat(database().queryForObject("select reserved from inventory where sku=?", Integer.class, SKU))
                .isEqualTo(2);
    }

    @When("the payment completion is reported twice as {word}")
    public void completeTwice(String outcome) throws Exception {
        String body = "{\"outcome\":\"%s\"}".formatted(outcome);
        for (int attempt = 0; attempt < 2; attempt++) {
            send("PUT", orderPath + "/payment/completion", token, body, 200);
        }
    }

    @Then("the order is {word} with payment {word}")
    public void orderState(String orderState, String paymentState) throws Exception {
        String order = send("GET", orderPath, token, "", 200);
        assertThat(JsonPath.<String>read(order, "$.state")).isEqualTo(orderState);
        assertThat(JsonPath.<String>read(order, "$.paymentState")).isEqualTo(paymentState);
    }

    @Then("notebook stock is {int} with no units reserved")
    public void stock(int onHand) {
        assertThat(database().queryForMap("select on_hand, reserved from inventory where sku=?", SKU))
                .containsEntry("on_hand", onHand).containsEntry("reserved", 0);
    }

    @Then("exactly one {word} event is recorded")
    public void oneEvent(String event) {
        UUID orderId = UUID.fromString(orderPath.substring(ORDERS.length() + 1));
        assertThat(database().queryForObject("""
                select count(*) from order_events where order_id=? and event_type=?
                """, Long.class, orderId, event)).isEqualTo(1L);
    }

    @Then("a different customer cannot read the order")
    public void crossAccountRead() throws Exception {
        send("GET", orderPath, register(), "", 404);
    }

    private String register() throws Exception {
        String credentials = """
                {"email":"%s@example.test","password":"%s"}
                """.formatted(UUID.randomUUID(), UUID.randomUUID());
        send("POST", "/accounts", null, credentials, 201);
        return JsonPath.read(send("POST", "/auth/login", null, credentials, 200), "$.accessToken");
    }

    private String send(String method, String path, String bearer, String body, int expected) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(api + path)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .method(method, body.isEmpty() ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("%s %s", method, path).isEqualTo(expected);
        return response.body();
    }

    private static JdbcTemplate database() {
        return application.getBean(JdbcTemplate.class);
    }
}
