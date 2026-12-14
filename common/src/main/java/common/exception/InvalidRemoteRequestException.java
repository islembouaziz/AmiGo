package common.exception;

import java.rmi.RemoteException;

/** Erreur distante typée pour une requête invalide envoyée par un client. */
public class InvalidRemoteRequestException extends RemoteException {
    private static final long serialVersionUID = 1L;

    public InvalidRemoteRequestException(String message) {
        super(message);
    }
}