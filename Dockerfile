# syntax=docker/dockerfile:1.7
#
# forge-dashboard: the Vidocq distribution of forge-dashboard-app on a Java 25 JRE.
# Build it first, on the host or in CI:  ./mvnw -ntp -B -U package -DskipTests
# (it writes forge-dashboard-app/target/forge-dashboard-app-<version>/: bin/, lib/, app/).
#
FROM bellsoft/liberica-openjre-debian:25

LABEL org.opencontainers.image.source="https://codefloe.com/VidocqTools/forge-dashboard"
LABEL org.opencontainers.image.title="forge-dashboard"
LABEL org.opencontainers.image.licenses="Apache-2.0"

# wget for the healthcheck.
RUN apt-get update && apt-get install -y --no-install-recommends wget ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --home-dir /app --shell /usr/sbin/nologin dashboard

COPY forge-dashboard-app/target/forge-dashboard-app-*/ /app/
# The launcher comes out of the build as rwxr--r--: make it runnable by the non-root user.
RUN chmod -R a+rX /app && chmod 755 /app/bin/forge-dashboard-app.sh
WORKDIR /app

# The heap is 70 % of the container's memory (the JVM default, 25 %, is 256 MiB in 1 GiB). When it runs out the process
# exits, and the restart policy brings the service back: a JVM that survives an OutOfMemoryError stays up and answers
# nothing (the 502 of 2026-12-30). The dump goes to /dumps, the one that holds the OAuth tokens in memory: never
# publish it; it is overwritten by none, so empty the directory after reading one.
RUN mkdir /dumps && chown dashboard /dumps
ENV JAVA_OPTS="-Dvaadin.productionMode=true -XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError \
 -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/dumps"

USER dashboard
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -qO- http://localhost:8080/healthz || exit 1

ENTRYPOINT ["/app/bin/forge-dashboard-app.sh"]
