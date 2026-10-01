/**
 * Automatic grading of coding tasks. After the deadline the runner grades each candidate's final
 * workspace with the teacher's hidden tests, in a sandbox of the shared pool, and the JUnit results
 * become the task's points (the share of tests passed). Before an exam the same tests must pass
 * against the teacher's reference solution; after fixing a test the teacher can rejudge. Teachers
 * also review a candidate's code against the starter project, and read the gradebook.
 */
package com.proctorlab.platform.grading;
