# syntax=docker/dockerfile:1
# C and C++ with GCC, CMake and clangd (code completion) in code-server.
FROM codercom/code-server:4.139.1
USER root
RUN apt-get update && apt-get install -y --no-install-recommends build-essential cmake gdb clangd \
 && rm -rf /var/lib/apt/lists/*
COPY check.sh run.sh test.sh grade.sh /opt/proctorlab/
RUN chmod 755 /opt/proctorlab/check.sh /opt/proctorlab/run.sh /opt/proctorlab/test.sh /opt/proctorlab/grade.sh \
 && mkdir /opt/proctorlab/baseline && chown coder:coder /opt/proctorlab/baseline

USER coder
COPY --chown=coder:coder workspace/ /home/coder/workspace/
WORKDIR /home/coder/workspace
# The starter project as the teacher built it: grading starts from it (a reference check) and takes the
# candidate's build file from it.
RUN cp -a /home/coder/workspace/. /opt/proctorlab/baseline/
RUN code-server --install-extension llvm-vs-code-extensions.vscode-clangd \
 && mkdir -p /home/coder/.local/share/code-server/User \
 && printf '{"workbench.startupEditor": "none", "security.workspace.trust.enabled": false, "telemetry.telemetryLevel": "off", "chat.disableAIFeatures": true, "workbench.secondarySideBar.defaultVisibility": "hidden", "extensions.autoCheckUpdates": false, "extensions.autoUpdate": false, "clangd.path": "/usr/bin/clangd"}\n' \
    > /home/coder/.local/share/code-server/User/settings.json
ENTRYPOINT ["/usr/bin/entrypoint.sh", "--bind-addr", "0.0.0.0:8080", "--auth", "none", "--disable-telemetry", "--disable-update-check", "--disable-workspace-trust", "/home/coder/workspace"]
