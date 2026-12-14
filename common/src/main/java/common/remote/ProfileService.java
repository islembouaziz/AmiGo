package common.remote;

import common.dto.NicknameAvailabilityResult;
import common.dto.Profile;
import common.dto.RegistrationResult;
import common.exception.InvalidRemoteRequestException;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Contrat RMI pour inscription et controle serveur des pseudos. */
public interface ProfileService extends Remote {
    RegistrationResult register(Profile profile)
            throws RemoteException, InvalidRemoteRequestException;

    NicknameAvailabilityResult checkNickname(String nickname)
            throws RemoteException, InvalidRemoteRequestException;

    String getUserIdByToken(String token)
            throws RemoteException;
}
