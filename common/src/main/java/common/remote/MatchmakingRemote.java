package common.remote;

import common.dto.MatchRequest;
import common.dto.MatchResponse;
import java.rmi.Remote;
import java.rmi.RemoteException;

/** Contrat RMI du service de recherche de partenaire. */
public interface MatchmakingRemote extends Remote {
    MatchResponse requestMatch(MatchRequest request) throws RemoteException;
    MatchResponse pollMatchResult(String userId) throws RemoteException;
    void cancelMatch(String userId) throws RemoteException;
}