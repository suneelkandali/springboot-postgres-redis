# Spring Boot Postgres Redis POC

This repository contains a Spring Boot microservice that stores employee data in PostgreSQL and caches read requests in Redis. After cloning the repo, you can run the full application locally with Docker Compose, using PostgreSQL for persistence and Redis for fast read-through caching.

The project starts three services locally:

- PostgreSQL as the persistent relational database
- Redis as the distributed cache for employee lookups
- Spring Boot app providing REST APIs for employee CRUD operations

The application is designed so that `GET /api/employees/{id}` checks Redis first, then falls back to Postgres when needed, reducing repeated database reads and improving response speed.

## Project structure

- `Dockerfile` - multi-stage build for the Spring Boot app
- `docker-compose.yml` - starts PostgreSQL, Redis, and the Spring Boot service
- `pom.xml` - Maven project configuration
- `src/main/java/com/example/employee/` - application sources
  - `EmployeeApplication.java` - main Spring Boot app class
  - `controller/EmployeeController.java` - REST API endpoints
  - `entity/Employee.java` - JPA entity
  - `repository/EmployeeRepository.java` - Spring Data repository
  - `service/EmployeeService.java` - business logic and Redis caching
  - `config/RedisConfig.java` - Redis cache configuration
- `src/main/resources/application.properties` - Spring Boot config

## Prerequisites

These instructions are written for a Mac laptop.

- macOS
- Docker Desktop
- Maven installed (or use a local Maven wrapper if added later)
- DBeaver installed for PostgreSQL access
- RedisInsight installed for Redis access

## Install DBeaver and RedisInsight with Homebrew

If you use Homebrew, install the tools with:

```bash
brew install --cask dbeaver-community
brew install --cask redisinsight
```

Then open them from Spotlight or via:

```bash
open -a DBeaver
open -a "RedisInsight"
```

## Run locally with Docker Compose

1. Clone the repository and change into the project directory:

```bash
git clone <repo-url>
cd springboot-postgres-redis-poc
```

2. If you have a local Redis server running on port `6379`, stop it first so Docker can bind the container port safely:

```bash
brew services stop redis
```

3. Start the application stack:

```bash
docker compose down

docker compose up -d --build
```

4. Confirm the services are running:

```bash
docker compose ps
```

## Application endpoints

- Create employee: `POST http://localhost:8080/api/employees`
- Get employee by ID: `GET http://localhost:8080/api/employees/{id}`
- Update employee: `PUT http://localhost:8080/api/employees/{id}`
- Delete employee: `DELETE http://localhost:8080/api/employees/{id}`

## Example curl commands

Create employees:

```bash
curl -X POST http://localhost:8080/api/employees \
  -H 'Content-Type: application/json' \
  -d '{"name":"Alice","email":"alice@example.com","department":"HR"}'

curl -X POST http://localhost:8080/api/employees \
  -H 'Content-Type: application/json' \
  -d '{"name":"Bob","email":"bob@example.com","department":"Engineering"}'
```

Fetch employees:

```bash
curl http://localhost:8080/api/employees/1
curl http://localhost:8080/api/employees/2
```

Update an employee:

```bash
curl -X PUT http://localhost:8080/api/employees/1 \
  -H 'Content-Type: application/json' \
  -d '{"name":"Alice Updated","email":"alice.updated@example.com","department":"HR"}'
```

Delete an employee:

```bash
curl -X DELETE http://localhost:8080/api/employees/1
```

## Verify PostgreSQL with DBeaver

1. Open DBeaver.
2. Create a new connection for PostgreSQL.
3. Use these connection settings:
   - Host: `localhost`
   - Port: `5432`
   - Database: `employee_db`
   - User: `postgres_user`
   - Password: `postgres_password`
4. Connect and inspect the `employee` table in the `employee_db` database.

## Verify Redis with RedisInsight

1. Open RedisInsight.
2. Create a new Redis connection.
3. Use these connection settings:
   - Host: `127.0.0.1`
   - Port: `6379`
   - Database: `0`

> If RedisInsight does not show cache keys, make sure your local Redis server is stopped and Docker is using port `6379` for the container.

4. Refresh the database view and check for keys matching `employees::*`.

## Inspect Redis cache directly

To inspect Redis cache keys from the container:

```bash
docker exec employee-redis redis-cli keys 'employees*'
```

To inspect a cached employee entry:

```bash
docker exec employee-redis redis-cli get employees::1
```

## Error handling and downstream connectivity

This application includes explicit handling for downstream cache and database availability:

- `200 OK` when the employee is found by cache or database
- `404 Not Found` when the employee ID is not present in Redis or Postgres
- `503 Service Unavailable` when Postgres is unavailable and the employee is not available in the Redis cache
- `500 Internal Server Error` for other unexpected application failures

Behavior for `GET /api/employees/{id}`:

- the service checks Redis cache first
- if the cache contains the employee, the cached record is returned immediately
- if the cache misses, Postgres is queried and the result is written back to Redis
- if Postgres is unavailable, the service falls back to Redis cache and returns the cached employee if present
- if neither Redis nor Postgres can provide the employee, the service returns `404 Not Found`

When Redis is unavailable, cache read/write failures are logged and the service continues to operate against Postgres if it is available.

## Notes

- The Redis cache keys are created by Spring Cache using the cache name `employees`.
- The Docker Compose file currently exposes Redis on host port `6379`, so local Redis must be stopped or remapped.
- If you want to avoid a port conflict, change the Redis service port mapping in `docker-compose.yml` to a different host port, for example `6380:6379`.
