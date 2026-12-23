# Base images are pinned by digest, so a rebuild cannot silently pick up a different one
FROM eclipse-temurin:21-jdk-noble@sha256:94b1944cddd1829ecf6adec6f7b0dd9eb8727320d91309cf053ee9429baf5630 AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# The tests need Docker (Testcontainers) and run in CI
RUN ./mvnw -B -q -DskipTests package \
    && java -Djarmode=tools -jar target/*.jar extract --destination app \
    && mv app/*.jar app/app.jar

FROM eclipse-temurin:21-jre-noble@sha256:24993b031606539deb2743c4623a63285995177fcabbf8f99378a241dddab5f7
WORKDIR /app
COPY --from=build /build/app ./
RUN useradd --system --no-create-home ewallet
# Settings and secrets come from environment variables at run time, never from the image.
# These options are for small hosts: the C1 compiler and the serial collector start faster on a
# fraction of a CPU, and half of the memory is left for everything outside the heap.
ENV JDK_JAVA_OPTIONS="-XX:MaxRAMPercentage=50 -XX:TieredStopAtLevel=1 -XX:+UseSerialGC"
# Starts the application once, without a database, and stores the loaded classes in app.jsa, which
# shortens every later start. The values are placeholders that exist only in this step.
RUN DB_PASSWORD=unused DB_APP_PASSWORD=unused JWT_SECRET=placeholder-for-the-class-archive-only \
    java -XX:ArchiveClassesAtExit=app.jsa -Dspring.context.exit=onRefresh \
    -Dspring.flyway.enabled=false -Dspring.jpa.hibernate.ddl-auto=none \
    -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
    -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
    -jar app.jar
USER ewallet
ENTRYPOINT ["java", "-XX:SharedArchiveFile=app.jsa", "-jar", "app.jar"]
