/**
 * Workspaces: one light IDE container (code-server) per attempt, reached through the gateway with a
 * workspace token, saved every few minutes and frozen at the deadline; and the runs of the
 * candidate's code, which execute in a pool of sandboxes shared by everyone instead of in the
 * workspace. The Runner Node carries the commands out (they leave through the outbox) and reports
 * back over RabbitMQ.
 */
package com.proctorlab.platform.workspace;
