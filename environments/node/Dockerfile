# syntax=docker/dockerfile:1
# Node.js 24 in code-server, with the packages of package.json installed at build time.
FROM node:24-bookworm-slim AS node

FROM codercom/code-server:4.139.1
USER root
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -s /usr/local/lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm \
 && ln -s /usr/local/lib/node_modules/npm/bin/npx-cli.js /usr/local/bin/npx
COPY check.sh run.sh test.sh grade.sh /opt/proctorlab/
RUN chmod 755 /opt/proctorlab/check.sh /opt/proctorlab/run.sh /opt/proctorlab/test.sh /opt/proctorlab/grade.sh \
 && mkdir /opt/proctorlab/baseline && chown coder:coder /opt/proctorlab/baseline

USER coder
COPY --chown=coder:coder workspace/ /home/coder/workspace/
WORKDIR /home/coder/workspace
# The starter project as the teacher built it: grading starts from it (a reference check) and takes the
# candidate's build file from it.
RUN cp -a /home/coder/workspace/. /opt/proctorlab/baseline/
# The packages are installed next to the workspace, not in it: Node finds them from there, and a
# run only copies the candidate's files, not thousands of package files.
RUN cp package.json /home/coder/package.json \
 && cd /home/coder && npm install --no-audit --no-fund \
 && rm -f /home/coder/package.json /home/coder/package-lock.json \
 && npm config set offline true
RUN mkdir -p /home/coder/.local/share/code-server/User \
 && printf '{"workbench.startupEditor": "none", "security.workspace.trust.enabled": false, "telemetry.telemetryLevel": "off", "chat.disableAIFeatures": true, "workbench.secondarySideBar.defaultVisibility": "hidden", "extensions.autoCheckUpdates": false, "extensions.autoUpdate": false}\n' \
    > /home/coder/.local/share/code-server/User/settings.json
ENTRYPOINT ["/usr/bin/entrypoint.sh", "--bind-addr", "0.0.0.0:8080", "--auth", "none", "--disable-telemetry", "--disable-update-check", "--disable-workspace-trust", "/home/coder/workspace"]
