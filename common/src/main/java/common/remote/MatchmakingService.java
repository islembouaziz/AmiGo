package common.remote;

import common.dto.MatchMode;
import common.dto.MatchResult;
import common.exception.InvalidRemoteRequestException;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Contrat RMI du matchmaking, execute integralement sur le serveur. */
public interface MatchmakingService extends Remote {
    MatchResult findStranger(String userId)
            throws RemoteException, InvalidRemoteRequestException;

    MatchResult findStranger(String userId, MatchMode mode)
            throws RemoteException, InvalidRemoteRequestException;

    void skip(String userId)
            throws RemoteException, InvalidRemoteRequestException;

    String getPartnerOf(String userId)
            throws RemoteException;

    MatchResult getMatchResult(String userId)
            throws RemoteException;
}
