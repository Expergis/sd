# SD — distributed messaging platform (REST + gRPC + Kafka)

Two iterations of a distributed messaging system built in Java. Project 1
establishes the service architecture; project 2 adds multi-organisation support,
replication, TLS and an external mail integration.

| Iteration | Scope | Stack |
| --- | --- | --- |
| [`project1/`](project1/) | Users and messages services, exposed over REST and gRPC, with a REST gateway, multicast discovery and database persistence | Java, Jersey, gRPC/Protobuf, Hibernate, HSQLDB, Docker |
| [`project2/`](project2/) | Multi-organisation deployment, Kafka-based replication, mutual TLS, admin APIs and Zoho Mail synchronisation | Java, Kafka, TLS/keystores, ScribeJava/OAuth2, gRPC, Jersey |

## Technical highlights

- **Two protocol surfaces over one service layer** — the same domain services are
  exported through REST resources and gRPC controllers, so the protocol choice is
  independent of the business logic.
- **Gateway/facade** — a REST gateway aggregates the users and messages services
  behind a single entry point.
- **Service discovery** — servers announce their name and URI over UDP multicast
  at a fixed period; clients cache endpoints and resolve services dynamically
  instead of hard-coding hosts.
- **Persistence** — Hibernate over HSQLDB with a thread-scoped session context,
  mapping users, messages and inbox entries.
- **Replication (project 2)** — message operations are published to Kafka and
  applied by replicas. Operations carry an origin identifier and are applied
  through explicit sync points, so replayed records are idempotent.
- **Security (project 2)** — per-domain server keystores and a shared truststore
  for mutual TLS; the configuration supports several organisations
  (`ourorg0`, `ourorg1`, `ourorg2`) in the same deployment.
- **External integration (project 2)** — a Zoho Mail bridge authenticates with
  OAuth2 and mirrors external mail into the internal message model.
- **Packaging** — Maven shaded jars and Docker images; the course test harness
  drives multi-container runs on a dedicated Docker network.

## Repository layout

```
project1/    service architecture, REST + gRPC, gateway, discovery, persistence
project2/    multi-org, Kafka replication, TLS, admin API, Zoho integration
```

Each project has its own README with build and run instructions.

## Configuration and secrets

- Server endpoints and ports live in `messages.props`.
- Project 2's Zoho credentials are **placeholders** in this repository. Put real
  values only in a local, untracked copy — never commit tokens.
- TLS keystores are generated locally with `project2/keyGen3.sh` and are not
  committed.

## Coursework

Originally developed for the Distributed Systems course (SD 2025/26) at
FCT-NOVA, with Sara Martins. Course lab exercises are intentionally not included.
