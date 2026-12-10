# AccessMapper

_This microservice serves as a bridge between the Active Directory service and internal systems, managing access
mappings and translating Active Directory groups into corresponding internal access groups._

## Getting Started

### Prerequisites

- **Java 25 or higher**
- **Maven**
- **MariaDB**
- **Git**
- **[Dependent Microservices](#dependencies)**

### Installation

1. **Clone the repository:**

   ```bash
   git clone https://github.com/Sundsvallskommun/api-service-access-mapper.git
   cd api-service-access-mapper
   ```
2. **Configure the application:**

   Before running the application, you need to set up configuration settings.
   See [Configuration](#Configuration)

   **Note:** Ensure all required configurations are set; otherwise, the application may fail to start.

3. **Ensure dependent services are running:**

   If this microservice depends on other services, make sure they are up and accessible.
   See [Dependencies](#dependencies) for more details.

4. **Build and run the application:**

   ```bash
   mvn spring-boot:run
   ```

## Dependencies

This microservice depends on the following services:

- **Active Directory**
  - **Purpose:** API-service front for Active Directory. Allows the service to query user groups.
  - **Documentation:
    ** [Documentation on confluence](https://sundsvall.atlassian.net/wiki/spaces/SKA/pages/1199931472/ActiveDirectory)
  - **Setup Instructions:** Refer to its documentation for installation and configuration steps.

Ensure that these services are running and properly configured before starting this microservice.

## API Documentation

Access the API documentation via Swagger UI:

- **Swagger UI:** [http://localhost:8080/api-docs](http://localhost:8080/api-docs)

Alternatively, refer to the `openapi.yml` file located in the project's root directory for the OpenAPI specification.

## Usage

### API Endpoints

Refer to the [API Documentation](#api-documentation) for detailed information on available endpoints.

### Example Request

```bash
curl -X GET http://localhost:8080/api/2281/mynamespace/access/ad/joe01doe
```

## Configuration

Configuration is crucial for the application to run successfully. Ensure all necessary settings are configured in
`application.yml`.

### Key Configuration Parameters

- **Server Port:**

  ```yaml
  server:
    port: 8080
  ```
- **Database Settings:**

  ```yaml
  spring:
    datasource:
      url: jdbc:mysql://localhost:3306/your_database
      username: your_db_username
      password: your_db_password
  ```
- **External Service URLs:**

  ```yaml
  integration:
    service:
      url: http://dependency_service_url
      oauth2:
        client-id: some-client-id
        client-secret: some-client-secret

  service:
    oauth2:
      token-url: http://dependecy_service_token_url
  ```

### Database Initialization

The project is set up with [Flyway](https://github.com/flyway/flyway) for database migrations. Flyway is disabled by
default, so you will have to enable it to automatically populate the database schema upon application startup.

```yaml
spring:
  flyway:
    enabled: true
```

- **No additional setup is required** for database initialization, as long as the database connection settings are
  correctly configured.

### Access control

Who may read and change the access configuration (`/{municipalityId}/{namespace}/access-config/**`) is decided by
access-mapper's own model. The lookup `/{municipalityId}/{namespace}/access/ad/{adId}` is not affected.

- **Rights** are access of type `resource` in access-mapper's own namespace (`authorization.namespace`, default
  `ACCESS_MAPPER`), given to AD groups and users like any other access. The pattern names a namespace and the groups or
  users in it, e.g. `MY_NAMESPACE/group/<AD group GUID>` or `MY_NAMESPACE/user/**`. The level is `R` (read) or `RW`
  (read and write).
- **An admin of a namespace may only change that namespace.** `**` covers every namespace except access-mapper's own.
- **access-mapper's own namespace** can only be changed by a full superuser (`**` and `ACCESS_MAPPER/**`, both `RW`),
  so no delegated admin can create admins or superusers. Reading it takes a pattern that names it, e.g.
  `ACCESS_MAPPER/user/**` at `R`.
- **Nobody may give themselves access**: changing one's own user entry, or a group one is a member of, is denied.
  A full superuser (`**` and `ACCESS_MAPPER/**`, both `RW`) is exempt in access-mapper's own namespace only, as they
  hold every right there already.
- **The caller** is the WSO2 user of the gateway JWT (e.g. access-loader); its rights are stored as user
  `wso2:<WSO2 user>`, so it can never be mistaken for an AD account. The JWT is only trusted when dept44 verifies it
  (`dept44.jwt-verification`), with `authorization.wso2.header-name` set to one of its verifiers' headers.
- **Calls on behalf of a user**: a WSO2 user listed in `authorization.wso2.trusted-users` may name the AD account it
  calls for in `X-Sent-By` (`<adAccount>; type=adAccount`), and that user's rights then apply, until a verified identity
  is available. From any other caller `X-Sent-By` is ignored and the caller is judged as itself.
- **Unauthorized calls** get 403 and are logged. List endpoints return only what the caller may read.

```yaml
authorization:
  mode: 'LOG'            # 'OFF' (default), 'LOG' (log what would be denied) or 'ENFORCE'
  namespace: ACCESS_MAPPER
  wso2:
    header-name: x-jwt-assertion
    user-claim: sub
    trusted-users:       # WSO2 users that may send X-Sent-By
      - <draken-avvikelse WSO2 user>
```

**Rollout**

1. Add the first superuser without the API: [tools/db_scripts/seed-first-admin.sql](tools/db_scripts/seed-first-admin.sql)
   (an AD group or a single AD account; any group will do in test).
2. Set `mode: 'LOG'` and give the current callers rights through the API, as the superuser, e.g.
   `POST /2281/ACCESS_MAPPER/access-config/user` with user id `wso2:<access-loader's WSO2 user>` and pattern
   `<namespace>/user/**` `RW`.
3. Check the log for `Access control (LOG): would deny` until no expected call shows up.
4. Set `mode: 'ENFORCE'`.

### Additional Notes

- **Application Profiles:**

  Use Spring profiles (`dev`, `prod`, etc.) to manage different configurations for different environments.

- **Logging Configuration:**

  Adjust logging levels if necessary.

## Contributing

Contributions are welcome! Please
see [CONTRIBUTING.md](https://github.com/Sundsvallskommun/.github/blob/main/.github/CONTRIBUTING.md) for guidelines.

## License

This project is licensed under the [MIT License](LICENSE).Sundsvallskommun_api-service-access-mapper

## Code status

[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_api-service-access-mapper&metric=alert_status)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_api-service-access-mapper)
[![Reliability Rating](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_api-service-access-mapper&metric=reliability_rating)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_api-service-access-mapper)
[![Security Rating](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_api-service-access-mapper&metric=security_rating)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_api-service-access-mapper)
[![Maintainability Rating](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_api-service-access-mapper&metric=sqale_rating)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_api-service-access-mapper)
[![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_api-service-access-mapper&metric=vulnerabilities)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_api-service-access-mapper)
[![Bugs](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_api-service-access-mapper&metric=bugs)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_api-service-access-mapper)

---

© 2024 Sundsvalls kommun
