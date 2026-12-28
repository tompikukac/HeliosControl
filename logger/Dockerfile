FROM rust:1-alpine AS build
WORKDIR /build
COPY Cargo.toml Cargo.lock ./
COPY src ./src
RUN cargo build --release --locked

FROM scratch
COPY --from=build /build/target/release/helios-logger /helios-logger
USER 65534:65534
# A programnak nincs leállítási teendője, így a leállítás azonnali.
STOPSIGNAL SIGKILL
ENTRYPOINT ["/helios-logger"]
