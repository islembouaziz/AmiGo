package common.exception;

import java.rmi.RemoteException;

/** Exception RMI explicite pour une demande d'ami dont l'echeance est passee. */
public final class RequestExpiredException extends RemoteException {
    private static final long serialVersionUID = 1L;

    public RequestExpiredException(String message) {
        super(message);
    }
}
