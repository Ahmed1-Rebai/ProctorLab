#!/bin/sh
# Starts code-server for a candidate (the entrypoint of every environment image).
#
# In an exam the Runner Node starts the container with a read-only root file system, and gives it
# three small RAM disks: the project (/home/coder/workspace, a volume, so that it can be archived),
# the editor's own data (PROCTORLAB_IDE_DATA) and /tmp. Nothing else can be written, so a program
# that fills "the disk" only fills a RAM disk of a few hundred MB, never the host. Without
# PROCTORLAB_IDE_DATA (a plain `docker run` of the image) the editor uses its usual folders.
set -e
DEFAULTS=/home/coder/.local/share/code-server
extra=""
if [ -n "$PROCTORLAB_IDE_DATA" ]; then
	mkdir -p "$PROCTORLAB_IDE_DATA/User" "$PROCTORLAB_IDE_DATA/config"
	# The settings of the image (no AI chat, no telemetry, the language server's memory) go with it.
	cp -a "$DEFAULTS/User/." "$PROCTORLAB_IDE_DATA/User/" 2>/dev/null || true
	extra="--user-data-dir $PROCTORLAB_IDE_DATA --extensions-dir $DEFAULTS/extensions --config $PROCTORLAB_IDE_DATA/config/config.yaml"
fi
# A workspace being restored from an autosave: the Runner Node puts the files in the project, then creates this marker.
# (Waiting here, before the starter project is copied, keeps files the candidate deleted from coming back.)
if [ -n "$PROCTORLAB_RESTORE" ]; then
	i=0
	while [ ! -e /home/coder/workspace/.proctorlab-restored ] && [ "$i" -lt 240 ]; do
		sleep 0.25
		i=$((i + 1))
	done
	rm -f /home/coder/workspace/.proctorlab-restored
fi
# The project's RAM disk starts empty: put the starter project in it.
if [ -z "$(ls -A /home/coder/workspace 2>/dev/null)" ] && [ -d /opt/proctorlab/baseline ]; then
	cp -a /opt/proctorlab/baseline/. /home/coder/workspace/
fi
# shellcheck disable=SC2086
exec /usr/bin/entrypoint.sh --bind-addr 0.0.0.0:8080 --auth none --disable-telemetry --disable-update-check --disable-workspace-trust $extra /home/coder/workspace
