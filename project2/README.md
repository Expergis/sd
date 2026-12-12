# SD project 2 — multi-organisation messaging with Kafka replication

Project 2 extends the project 1 architecture into a replicated,
multi-organisation deployment. Servers are grouped into organisations; message
operations are replicated between servers through Kafka, and external mail is
synchronised through Zoho Mail.

## What is added over project 1

- **Multi-organisation configuration** — user and message servers can be
  deployed for several organisations (`ourorg0`, `ourorg1`, `ourorg2`) with
  per-organisation identities.
- **Kafka replication** — message mutations are published as operations and
  consumed by replicas. Each operation carries an origin identifier; application
  is guarded by a sync point so duplicated Kafka records do not duplicate state
  changes.
- **Mutual TLS** — each service has a domain-specific keystore
  (`users.ourorgX`, `messagesN.ourorgX`); clients validate servers against a
  shared truststore.
- **Admin APIs** — REST and gRPC admin surfaces for user and message
  administration, in addition to the user-facing APIs.
- **External mail** — a Zoho Mail bridge authenticates with OAuth2, reads
  folders/messages and maps them into the internal model, and can reply through
  the external account.
- **Protocol versioning** — REST message resources carry a version filter, so
  clients can be served while the API evolves.

## Architecture

```text
 organisation 0                    organisation 1
 +-------------+                   +-------------+
 | users svc   |                   | users svc   |
 | REST/gRPC   |                   | REST/gRPC   |
 +------+------+                   +------+------+
        |                                 |
 +------+------+     Kafka topic   +------+------+
 | messages 0  | <===============> | messages 0  |
 | REST/gRPC   |   replication     | REST/gRPC   |
 +------+------+                   +------+------+
        |                                 |
        +----------- Zoho Mail -----------+
                 (OAuth2 bridge)
```

## Build

```bash
mvn package
```

## Configuration

`messages.props` contains service classes, ports, discovery settings, TLS
keystore lists and the Zoho proxy entry point. **The Zoho values are
placeholders** (`<ZOHO_CLIENT_ID>`, `<ZOHO_CLIENT_SECRET>`,
`<ZOHO_REFRESH_TOKEN>`); supply real credentials locally and never commit them.

## TLS keystores

Generate the keystores and truststore locally:

```bash
mkdir -p tls
cd tls
../keyGen3.sh
cd ..
```

The script uses `keytool` and expects a JDK 17 installation at the path used by
the course environment; adjust the `cacerts` path if your JDK differs. Generated
`*.ks` files and the `tls/` directory are git-ignored.

## Run

```bash
docker network create --driver=bridge --subnet=172.20.0.0/16 sdnet
docker build -t sd-project2 .
docker run --network=sdnet sd-project2
```

`test-sd-tp2.sh` wraps the course tester container for end-to-end runs, including
replication and external-mail scenarios.
