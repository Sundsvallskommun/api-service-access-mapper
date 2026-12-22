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
- **Managing rights and having access are separate**: an admin may give others any access within the namespace, groups or
  users they manage, even access they do not have themselves. Whoever creates the admin is responsible for the scope.
- **access-mapper's own namespace** can only be changed by a full superuser (`**` and `ACCESS_MAPPER/**`, both `RW`),
  so no delegated admin can create admins or superusers. Reading it takes a pattern that names it, e.g.
  `ACCESS_MAPPER/user/**` at `R`.
- **Nobody may give themselves access**: changing one's own user entry, or a group one is a member of, is denied.
  A full superuser (`**` and `ACCESS_MAPPER/**`, both `RW`) is exempt in access-mapper's own namespace only, as they
  hold every right there already.
- **The caller** is the calling system (e.g. access-loader), identified by a claim in a JWT: `authorization.client.id-claim`
  in the header `authorization.client.header-name`. Its rights are stored as user `client:<id>`, where the id is the value
  of the claim, unchanged, so it can never be mistaken for an AD account. The JWT is only trusted when dept44 verifies it
  (`dept44.jwt-verification`), with the header being one of its verifiers' headers.
- **Calls on behalf of a user**: a client may name the AD account it calls for in `X-Sent-By`
  (`<adAccount>; type=adAccount`), until a verified identity is available. Where it may do so is given by access of type
  `delegate` on its entry in access-mapper's own namespace, with the same patterns and levels as `resource`, e.g.
  `MY_NAMESPACE/**` `RW`. Such a call takes both a delegate right of the client and a resource right of the user:

  |                                     Call                                     |             Judged as             |
  |------------------------------------------------------------------------------|-----------------------------------|
  | No `X-Sent-By`                                                               | The client                        |
  | `X-Sent-By`, and the client has no delegate rights at all                    | The client, the header is ignored |
  | `X-Sent-By`, and the client has a delegate right matching the path and level | The user                          |
  | `X-Sent-By`, and the client only has delegate rights that do not match       | Nobody, 403                       |
  | The client has delegate rights, but `X-Sent-By` is not a valid AD account    | Nobody, 403                       |

  As for `resource`, `**` does not reach access-mapper's own namespace.

- **Unauthorized calls** get 403 and are logged. List endpoints return only what the caller may read, which for a call on
  behalf of a user is what both the client and the user may read.

```yaml
authorization:
  mode: 'LOG'            # 'OFF' (default), 'LOG' (log what would be denied) or 'ENFORCE'
  namespace: ACCESS_MAPPER
  client:
    header-name: <header>  # holds the JWT; required for 'LOG' and 'ENFORCE', the service does not start without it
    id-claim: sub          # the claim that identifies the calling system
```

**Rollout**

1. Before deploying, find existing entries whose id is no longer accepted:
   [tools/db_scripts/find-invalid-identifiers.sql](tools/db_scripts/find-invalid-identifiers.sql). `userId` and `groupId`
   are required and restricted to printable ASCII except space on `POST` and `PUT`, also with `mode: 'OFF'`, so such an
   entry can not be updated without changing its id.
2. Add the first superuser without the API: [tools/db_scripts/seed-first-admin.sql](tools/db_scripts/seed-first-admin.sql)
   (an AD group or a single AD account; any group will do in test). It also gives the client the superusers use the
   delegate right `ACCESS_MAPPER/**`, without which they can not administer anything in `ENFORCE`.
3. Turn on JWT verification (`dept44.jwt-verification`), still with `mode: 'OFF'`. **This affects every API endpoint, the
   lookup `/access/ad/{adId}` included**: a call without a valid JWT gets 401, whatever `authorization.mode` is. So first
   - check that all callers of the lookup, and of the other endpoints, come through the gateway that adds the JWT, and do
     not call the service directly, e.g. inside the cluster;
   - do not exempt the lookup with `excluded-paths`: access-mapper trusts no JWT if any path is excluded, so no client
     would be identified.

   Let it run until no expected call gets 401 before going on.

4. Set `client.header-name`, `client.id-claim` and `mode: 'LOG'`, and give the current clients rights through the API, as
   the superuser, e.g. `POST /2281/ACCESS_MAPPER/access-config/user` with user id `client:<access-loader's id>`, type
   `resource` and pattern `<namespace>/user/**` `RW`. A client that calls on behalf of its users needs type `delegate`
   instead.

5. Check the log for `Access control (LOG): would deny` until no expected call shows up.

6. Set `mode: 'ENFORCE'`.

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
