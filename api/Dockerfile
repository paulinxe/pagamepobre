# ─── Stage: builder ────────────────────────────────────────────────────────────
# Compiles the Spring Boot fat JAR. Used by the runtime stage and CI.
FROM maven:3-eclipse-temurin-25 AS builder
WORKDIR /build

# TODO: Remove the MAVEN_OPTS below once ErrorProne supports Java 25 natively.
# ErrorProne 2.36.0 hooks into internal javac APIs that are module-protected in JDK 25+.
# These flags export/open the required packages so compilation can succeed.
# Track: https://github.com/google/error-prone/issues — look for "Java 25" or "JDK 25".
ENV MAVEN_OPTS="\
--add-exports=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.main=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.model=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.processing=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED \
--add-opens=jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED \
--add-opens=jdk.compiler/com.sun.tools.javac.comp=ALL-UNNAMED"

COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q package -DskipTests

# ─── Stage: dev ────────────────────────────────────────────────────────────────
# Full JDK + Maven for source-mounted hot reload via docker compose --profile dev.
# Source is bind-mounted at /workspace; build output uses a named volume at
# /var/maven-target (see CMD -Dproject.build.directory) so Maven never writes
# under the bind mount (host UID vs container `app` would block target/classes).
# Set BUILD_UID/BUILD_GID to match the host (e.g. via Compose args from HOST_UID/HOST_GID)
# so bind-mounted files are owned correctly on the host. Defaults: 10001.
#
# The stock Maven image sets MAVEN_CONFIG=/root/.m2; we run Maven as non-root `app`,
# so we override HOME/MAVEN_CONFIG and use a tiny root entrypoint to chown named
# volumes (.m2, target) on start, then exec the upstream mvn-entrypoint as `app`.
FROM maven:3-eclipse-temurin-25 AS dev

# TODO: Remove the MAVEN_OPTS below once ErrorProne supports Java 25 natively.
# ErrorProne 2.36.0 hooks into internal javac APIs that are module-protected in JDK 25+.
# These flags export/open the required packages so compilation can succeed.
# Track: https://github.com/google/error-prone/issues — look for "Java 25" or "JDK 25".
ENV MAVEN_OPTS="\
--add-exports=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.main=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.model=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.processing=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED \
--add-exports=jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED \
--add-opens=jdk.compiler/com.sun.tools.javac.code=ALL-UNNAMED \
--add-opens=jdk.compiler/com.sun.tools.javac.comp=ALL-UNNAMED"

ARG BUILD_UID=10001
ARG BUILD_GID=10001
RUN groupadd -g ${BUILD_GID} app && \
    useradd -u ${BUILD_UID} -g app -s /bin/sh -m app && \
    mkdir -p /home/app/.m2 && \
    chown -R app:app /home/app
WORKDIR /workspace
ENV HOME=/home/app \
    MAVEN_CONFIG=/home/app/.m2
COPY docker-entrypoint-dev.sh /usr/local/bin/docker-entrypoint-dev.sh
RUN chmod +x /usr/local/bin/docker-entrypoint-dev.sh
EXPOSE 8080
ENTRYPOINT ["/usr/local/bin/docker-entrypoint-dev.sh"]
CMD ["mvn", "-Pdocker-dev-builddir", "spring-boot:run"]

# ─── Stage: runtime ────────────────────────────────────────────────────────────
# Minimal JRE only — no JDK, no Maven. Runs the Spring Boot fat JAR as non-root `app`.
# Pass BUILD_UID/BUILD_GID at build time to align with host volumes if needed.
FROM eclipse-temurin:25-jre AS runtime
ARG BUILD_UID=10001
ARG BUILD_GID=10001
RUN groupadd -g ${BUILD_GID} app && \
    useradd -u ${BUILD_UID} -g app -s /bin/sh -m app
WORKDIR /app
COPY --from=builder --chown=${BUILD_UID}:${BUILD_GID} /build/target/*.jar app.jar
RUN mkdir -p /var/log/pagamepobre && \
    chown app:app /var/log/pagamepobre
EXPOSE 8080
USER app
ENTRYPOINT ["java", "-jar", "app.jar"]
