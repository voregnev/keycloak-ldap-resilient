package org.keycloak.ldap.resilient;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

import javax.naming.CommunicationException;
import javax.naming.ServiceUnavailableException;

/**
 * Detects LDAP/JNDI connectivity failures in an exception cause chain.
 */
public final class CommunicationFailure {

    private CommunicationFailure() {
    }

    public static boolean isCommunicationFailure(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof CommunicationException
                    || c instanceof ServiceUnavailableException
                    || c instanceof UnknownHostException
                    || c instanceof SocketTimeoutException
                    || c instanceof ConnectException
                    || c instanceof NoRouteToHostException
                    || c instanceof SocketException) {
                return true;
            }
            String name = c.getClass().getName();
            if (name.endsWith("CommunicationException")
                    || name.endsWith("UnknownHostException")
                    || name.endsWith("SocketTimeoutException")
                    || name.endsWith("ConnectException")
                    || name.endsWith("NoRouteToHostException")
                    || name.endsWith("SocketException")) {
                return true;
            }
            String msg = c.getMessage();
            if (msg == null) {
                continue;
            }
            String lower = msg.toLowerCase();
            if (lower.contains("unknownhostexception")
                    || lower.contains("unknown host")
                    || lower.contains("connection refused")
                    || lower.contains("connect timed out")
                    || lower.contains("read timed out")
                    || lower.contains("network is unreachable")
                    || lower.contains("no route to host")
                    || lower.contains("connection reset")) {
                return true;
            }
        }
        return false;
    }
}
