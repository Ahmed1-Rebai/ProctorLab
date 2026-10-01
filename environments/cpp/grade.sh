#!/bin/sh
# Grades: builds the teacher's hidden tests (the files named hidden_*.cpp, each a program that
# exits with 0 when it passes) with the candidate's "calculator" library, runs them with CTest and
# prints the JUnit report between marker lines.
cd /home/coder/workspace
cat >> CMakeLists.txt <<'CMAKE'

file(GLOB HIDDEN_TEST_SOURCES ${CMAKE_SOURCE_DIR}/hidden_*.cpp)
foreach(source ${HIDDEN_TEST_SOURCES})
  get_filename_component(name ${source} NAME_WE)
  add_executable(${name} ${source})
  target_link_libraries(${name} calculator)
  add_test(NAME ${name} COMMAND ${name})
endforeach()
CMAKE
cmake -S . -B /tmp/build -DCMAKE_BUILD_TYPE=Debug > /tmp/cmake.log 2>&1 || cat /tmp/cmake.log
cmake --build /tmp/build -- -k 2>&1 | tail -n 40
ctest --test-dir /tmp/build -R '^hidden_' --output-junit /tmp/report.xml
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
