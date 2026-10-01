#!/bin/sh
# Grades: runs the teacher's hidden tests (HIDDEN_TESTS lists their files) against the candidate's
# code and prints their JUnit report between marker lines.
cd /home/coder/workspace
python -m pytest $HIDDEN_TESTS -q -p no:cacheprovider --junitxml=/tmp/report.xml
# Nothing the candidate's code started may still be running (this script is the first process of the
# sandbox): stop it all, then print the reports, so that its output cannot pass for them.
for proc in /proc/[0-9]*; do
	pid=${proc#/proc/}
	[ "$pid" = "$$" ] || kill -9 "$pid" 2>/dev/null
done
sleep 0.3
echo "##PROCTORLAB-FINAL##"
if [ -f /tmp/report.xml ]; then
	echo "##PROCTORLAB-REPORT-BEGIN##"; cat /tmp/report.xml; echo; echo "##PROCTORLAB-REPORT-END##"
fi
exit 0
