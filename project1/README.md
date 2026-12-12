# SD project 1 — messaging services over REST and gRPC

A multi-service messaging backend. Users and messages are separate services;
each is available over both REST and gRPC, a REST gateway provides a single
entry point, and clients discover servers through UDP multicast.

## Architecture

```text
                    +-------------------+
   clients  ------> |  REST gateway     | ---+
   (REST/gRPC)      |  (users, messages)|    |
                    +-------------------+    |
                                             v
                    +---------------+   +----------------+
                    | users service |   | messages       |
                    | REST + gRPC   |   | service        |
                    +---------------+   | REST + gRPC    |
                            |           +----------------+
                            +--------+--------+
                                     |
                              Hibernate / HSQLDB
```

- **Users service** — create/read/update/delete users, authentication by
  password, search.
- **Messages service** — send messages, mailbox operations, inbox management.
- **Gateway** — exposes the same operations through REST and forwards to the
  appropriate service via the client factories.
- **Discovery** — servers periodically announce `name` and `uri` over multicast;
  clients resolve a service name to a live endpoint.
- **Persistence** — Hibernate entities for users, messages and inbox entries,
  backed by an in-memory HSQLDB by default.
- **Clients** — Java client implementations for both REST and gRPC, selected
  through a factory.

## Build

```bash
mvn package
```

The build generates Protobuf/gRPC stubs and a shaded jar.

## Run

`messages.props` lists the main classes and ports:

| Service | Port |
| --- | --- |
| Messages REST | 8080 |
| Users REST | 9090 |
| Gateway REST | 7000 |
| Messages gRPC | 8000 |
| Users gRPC | 9000 |

Start a server with its main class and the corresponding arguments, or use the
Docker image:

```bash
docker build -t sd-project1 .
docker network create --driver=bridge --subnet=172.20.0.0/16 sdnet
docker run --network=sdnet sd-project1
```

`test-sd-tp1.sh` / `test-sd-tp1.bat` wrap the course tester container for
end-to-end runs.

## Notes

- REST servers use Jersey on the JDK HTTP server; gRPC servers use Netty.
- Discovery uses an IPv4 multicast group (`226.226.226.226:2266`).
