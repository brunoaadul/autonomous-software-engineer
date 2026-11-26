# Autonomous AI Engineer

Java backend starter for the Autonomous Software Engineer project.

## Requirements

- JDK 21
- Maven 3.9+

## Run

```powershell
mvn spring-boot:run
```

The service starts on `http://localhost:8080`. Check that it is responding:

```powershell
Invoke-RestMethod http://localhost:8080/api/v1/health
```

## Test

```powershell
mvn test
```

## Project layout

```text
src/
  main/
    java/com/ase/
      api/             HTTP controllers and request/response types
      application/     Use cases and orchestration
      domain/          Core models and business rules
      infrastructure/  External integrations and persistence adapters
    resources/         Application configuration
  test/
    java/com/ase/      Automated tests
```

The application currently contains only a health endpoint as a startup
smoke test. The other packages establish boundaries for future features;
they intentionally contain no placeholder implementations.
