# OrderFlow

A Spring Boot order management application, starting with the first question at checkout. **What will these items cost?**

The API accepts product codes and quantities and returns an itemised quote in Indian rupees. Try it with the in-memory sample catalogue or switch to PostgreSQL with Spring Data JPA and Flyway. The sample mode runs on Java 21 without Docker or an API key.

[Windows setup and PostgreSQL guide](docs/local-setup.md) · [Full-stack Docker guide](docs/containers.md) · [Architecture and API reference](docs/architecture.md) · [AWS deployment guide](docs/aws-deployment.md) · [Accounts](docs/accounts.md) · [HTTP examples](docs/quotes.http) · [Development roadmap](docs/roadmap.md)

## Run locally

Install a JDK 21, then open the project as a Gradle project in IntelliJ IDEA or use the included wrapper. The first build downloads Gradle and dependencies.

```sh
git clone https://github.com/Mohith-027/orderflow.git
cd orderflow
./gradlew clean build
./gradlew bootRun
```

On Windows PowerShell use `.\gradlew.bat clean build` and `.\gradlew.bat bootRun` in the project directory. Visit [the local health endpoint](http://localhost:8080/actuator/health) to check that the application is up.

## Get a quote

Run this in another terminal or open [the HTTP examples](docs/quotes.http) in an HTTP client.

```sh
curl -sS http://localhost:8080/api/v1/quotes \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"MUG-01","quantity":2},{"sku":"PEN-01","quantity":3}]}'
```

<details>
<summary>Windows PowerShell example</summary>

```powershell
$body = '{"items":[{"sku":"MUG-01","quantity":2},{"sku":"PEN-01","quantity":3}]}'
Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/v1/quotes' -ContentType 'application/json' -Body $body | ConvertTo-Json -Depth 4
```

</details>

The two mugs cost ₹499.00 and the three pens cost ₹47.25. The subtotal is **₹546.25**.

```json
{
  "currency": "INR",
  "items": [
    {"sku": "MUG-01", "quantity": 2, "unitPricePaise": 24950, "lineTotalPaise": 49900},
    {"sku": "PEN-01", "quantity": 3, "unitPricePaise": 1575, "lineTotalPaise": 4725}
  ],
  "subtotalPaise": 54625
}
```

The sample catalogue contains `MUG-01` (₹249.50), `PEN-01` (₹15.75) and `BOOK-01` (₹125.00). A quote uses current prices and has no side effects. It excludes shipping and tax. It neither reserves stock nor places an order.

| POST /api/v1/quotes | Result |
| --- | --- |
| 1–20 distinct catalogue SKUs, 1–99 units per SKU | 200 and the calculated quote |
| Empty list, malformed input, invalid quantity or client-supplied price | 400 and a problem response |
| Repeated SKU or unknown product code | 422 and an explanation |

## Inside the application

Spring MVC routes the request to `QuoteController`. Jakarta Validation checks the request before `QuoteService` calculates the price. The service receives a `PriceCatalogue` through its constructor, so its tests can substitute a price lookup without loading Spring. The `postgres` profile replaces `SampleCatalogue` with `PostgresCatalogue`. A single query loads the requested prices. The response preserves the original item order.

Money stays in integer paise through multiplication and addition. A client can choose quantities only. Prices come from the server. Rejecting duplicate SKUs keeps a caller from splitting a line to bypass the quantity limit.

## Tests and next steps

Run `./gradlew test` for service tests and Spring MVC integration tests. Gradle writes the HTML report to `build/reports/tests/test/index.html`.

See the [development roadmap](docs/roadmap.md) for the plan covering persistence, security, inventory reservations and fulfilment.

## Storefront

Start the [PostgreSQL profile](docs/local-setup.md) on port 8080. In another terminal use Node.js 24 and run the following from the repository root.

```sh
cd web
npm ci --ignore-scripts
npm test
npm run build
npm run dev
```

Open the local Vite URL, search for `PEN-01` and open the item to read the current price. Choose **Sign in** and **Create account** with synthetic credentials. Open a product as a customer, choose **Add to cart**, adjust the quantity, then sign out and sign in to see your saved [cart](docs/accounts.md#customer-cart). The demo holds the access token in memory and signs out on reload, expiry or explicit sign-out. Vite proxies `/api` to Spring Boot. Serve the production build behind the same origin as the API.

Vitest uses simulated HTTP responses. To exercise the production build in a browser, run `npm run smoke` from `web` after building with the backend running against a **disposable, freshly seeded** database. This creates a synthetic customer. Set `CHROME_BIN` to your Chrome or Chromium executable if it differs from `/usr/bin/google-chrome`. The smoke test starts its own preview server on port 4173.
