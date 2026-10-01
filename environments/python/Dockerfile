# syntax=docker/dockerfile:1
# Python 3 in code-server, with the packages of requirements.txt installed at build time.
FROM codercom/code-server:4.139.1
USER root
RUN apt-get update && apt-get install -y --no-install-recommends python3 python3-venv \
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
RUN python3 -m venv /home/coder/.venv && /home/coder/.venv/bin/pip install --no-cache-dir -r requirements.txt
ENV PATH=/home/coder/.venv/bin:$PATH
RUN code-server --install-extension ms-python.python \
 && mkdir -p /home/coder/.local/share/code-server/User \
 && printf '{"workbench.startupEditor": "none", "security.workspace.trust.enabled": false, "telemetry.telemetryLevel": "off", "chat.disableAIFeatures": true, "workbench.secondarySideBar.defaultVisibility": "hidden", "extensions.autoCheckUpdates": false, "extensions.autoUpdate": false, "python.defaultInterpreterPath": "/home/coder/.venv/bin/python"}\n' \
    > /home/coder/.local/share/code-server/User/settings.json
ENTRYPOINT ["/usr/bin/entrypoint.sh", "--bind-addr", "0.0.0.0:8080", "--auth", "none", "--disable-telemetry", "--disable-update-check", "--disable-workspace-trust", "/home/coder/workspace"]
