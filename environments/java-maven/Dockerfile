# syntax=docker/dockerfile:1
# Java 25 and Maven in code-server. Dependencies and Maven plugins are downloaded here, at build
# time; the workspace then runs offline (Maven is set to offline mode).
FROM maven:3.9-eclipse-temurin-25 AS maven

FROM codercom/code-server:4.139.1
USER root
COPY --from=maven /opt/java/openjdk /opt/java/openjdk
COPY --from=maven /usr/share/maven /usr/share/maven
RUN ln -s /usr/share/maven/bin/mvn /usr/local/bin/mvn
ENV JAVA_HOME=/opt/java/openjdk PATH=/opt/java/openjdk/bin:$PATH
COPY check.sh run.sh test.sh grade.sh /opt/proctorlab/
RUN chmod 755 /opt/proctorlab/check.sh /opt/proctorlab/run.sh /opt/proctorlab/test.sh /opt/proctorlab/grade.sh \
 && mkdir /opt/proctorlab/baseline && chown coder:coder /opt/proctorlab/baseline

USER coder
COPY --chown=coder:coder workspace/ /home/coder/workspace/
WORKDIR /home/coder/workspace
# The starter project as the teacher built it: grading starts from it (a reference check) and takes the
# candidate's build file from it.
RUN cp -a /home/coder/workspace/. /opt/proctorlab/baseline/
# Everything a build and a test run need, including the plugins' own dependencies.
RUN mvn -B -q dependency:go-offline \
 && mvn -B -q verify -Dmaven.test.failure.ignore=true \
 && mvn -B -q clean \
 && printf '<settings><offline>true</offline></settings>\n' > /home/coder/.m2/settings.xml
# The Java language server is the biggest memory user of the editor (about 0.8 GB with its defaults), so
# its JVM is kept small: the project of an exam is small. Building and testing are not done here but in
# the shared pool.
RUN code-server --install-extension redhat.java \
 && mkdir -p /home/coder/.local/share/code-server/User \
 && printf '{"workbench.startupEditor": "none", "security.workspace.trust.enabled": false, "telemetry.telemetryLevel": "off", "chat.disableAIFeatures": true, "workbench.secondarySideBar.defaultVisibility": "hidden", "extensions.autoCheckUpdates": false, "extensions.autoUpdate": false, "java.configuration.updateBuildConfiguration": "automatic", "java.jdt.ls.vmargs": "-XX:+UseSerialGC -Xms16m -Xmx320m -XX:MaxMetaspaceSize=128m -XX:ReservedCodeCacheSize=48m -XX:TieredStopAtLevel=1 -Xss512k -Dsun.zip.disableMemoryMapping=true", "java.referencesCodeLens.enabled": false, "java.implementationsCodeLens.enabled": false, "java.import.gradle.enabled": false, "java.eclipse.downloadSources": false, "java.maven.downloadSources": false}\n' \
    > /home/coder/.local/share/code-server/User/settings.json
ENTRYPOINT ["/usr/bin/entrypoint.sh", "--bind-addr", "0.0.0.0:8080", "--auth", "none", "--disable-telemetry", "--disable-update-check", "--disable-workspace-trust", "/home/coder/workspace"]
