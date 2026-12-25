# Run OrderFlow on Windows

## Start with the sample catalogue

Use Git, a JDK 21 and PowerShell. In IntelliJ IDEA, open the folder that contains `settings.gradle`. When prompted, import the Gradle project, choose the wrapper and set the project SDK and Gradle JVM to JDK 21. The wrapper downloads the build tool on its first run.

```powershell
git clone https://github.com/Mohith-027/orderflow.git
cd orderflow
java -version
javac -version
.\gradlew.bat clean build
.\gradlew.bat bootRun
```

Check the health endpoint and submit a quote from a second PowerShell window.

```powershell
Invoke-RestMethod 'http://localhost:8080/actuator/health'
$cart = '{"items":[{"sku":"MUG-01","quantity":2},{"sku":"PEN-01","quantity":3}]}'
$quote = Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/quotes' -Method Post -ContentType 'application/json' -Body $cart
$quote.subtotalPaise
```

Expect `UP` and `54625` (₹546.25). Press Ctrl+C in the first window to stop the server.

## Use PostgreSQL instead

Use a local PostgreSQL 17 installation or Docker Desktop with Compose. Only the database runs in Docker. Spring Boot runs on your machine. Start with an unused local port 5432 and stop the sample server first.

For a new database volume, enter a unique local password when prompted. Reuse it for this volume on future starts. The password stays in this PowerShell session. Keep it out of source control.

```powershell
$env:ORDERFLOW_DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Local database password' -AsSecureString)).Password
docker compose up -d --wait postgres
.\gradlew.bat bootRun --args="--spring.profiles.active=postgres"
```

Repeat the same quote. Flyway creates the schema and inserts the starter products on first use. Hibernate validates the mapping. Subsequent launches keep existing data. Spring Data JPA fetches all requested prices in one query.

For an existing PostgreSQL server, create a dedicated empty database for OrderFlow, skip the Docker command and set the following environment variables before starting Spring Boot.

| Variable | Default or requirement |
| --- | --- |
| `ORDERFLOW_DB_URL` | `jdbc:postgresql://localhost:5432/orderflow` |
| `ORDERFLOW_DB_USER` | `orderflow` |
| `ORDERFLOW_DB_PASSWORD` | Required for the PostgreSQL profile |
| `ORDERFLOW_TEST_DB_URL` | Required for the PostgreSQL test task. Use a separate disposable database. |

## Test both profiles

The regular build tests the sample profile without Docker. To run the PostgreSQL suite too, stop the application and keep the database running. Use the same terminal that holds the password. Create the test database once per volume.

```powershell
docker compose exec postgres createdb -U orderflow orderflow_test
$env:ORDERFLOW_TEST_DB_URL = 'jdbc:postgresql://localhost:5432/orderflow_test'
.\gradlew.bat clean build postgresTest
```

CI starts a fresh PostgreSQL service for each build. The tests run the same quote requests against both catalogues. Database-specific tests also check invalid prices, invalid product codes, repeated migration and a changed price.

After testing, stop the service and clear local credentials. The named volume keeps your data.

```powershell
docker compose stop postgres
Remove-Item Env:ORDERFLOW_DB_PASSWORD
Remove-Item Env:ORDERFLOW_TEST_DB_URL
```

## Follow the project

On a clean local `main` branch, run `git pull --ff-only` before reviewing new changes. Use `git switch -c practice/quote-tests` to experiment separately. Try putting a breakpoint inside `QuoteService.calculate` and compare what Spring injects for each profile.
