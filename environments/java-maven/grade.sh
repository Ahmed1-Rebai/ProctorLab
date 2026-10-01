#!/bin/sh
# Grades: runs the teacher's hidden tests (HIDDEN_TESTS lists their files) against the candidate's
# code and prints their JUnit reports between marker lines.
cd /home/coder/workspace
# The build file is the teacher's, whatever the candidate did to theirs; and only the hidden tests
# run, so a test file of the candidate's (or one that does not compile) cannot get in the way.
cp /opt/proctorlab/baseline/pom.xml pom.xml
if [ -d src/test ]; then
	find src/test -type f | while read -r file; do
		keep=no
		for hidden in $HIDDEN_TESTS; do [ "$file" = "$hidden" ] && keep=yes; done
		[ "$keep" = no ] && rm -f "$file"
	done
fi
classes=""
for file in $HIDDEN_TESTS; do
	case "$file" in *.java) name=$(basename "$file" .java); classes="${classes:+$classes,}$name" ;; esac
done
mvn -B -o test -Dtest="$classes" -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true
# Nothing the candidate's code started may still be running (this script is the first process of the
# sandbox): stop it all, then print the reports, so that its output cannot pass for them.
for proc in /proc/[0-9]*; do
	pid=${proc#/proc/}
	[ "$pid" = "$$" ] || kill -9 "$pid" 2>/dev/null
done
sleep 0.3
echo "##PROCTORLAB-FINAL##"
for report in target/surefire-reports/TEST-*.xml; do
	[ -f "$report" ] || continue
	echo "##PROCTORLAB-REPORT-BEGIN##"; cat "$report"; echo; echo "##PROCTORLAB-REPORT-END##"
done
exit 0
