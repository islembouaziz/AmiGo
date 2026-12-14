package common.remote;

import common.dto.ChatMessage;
import common.dto.FriendProfile;
import common.dto.FriendRequestInfo;
import common.exception.InvalidRemoteRequestException;
import common.exception.RequestExpiredException;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/** Contrat RMI pour amis, demandes, messages et preferences relationnelles. */
public interface FriendService extends Remote {
    List<FriendProfile> getFriends(String userId)
            throws RemoteException, InvalidRemoteRequestException;

    List<ChatMessage> getMessages(String userId, String friendUserId)
            throws RemoteException, InvalidRemoteRequestException;

    FriendRequestInfo sendFriendRequest(String userId, String sessionId)
            throws RemoteException, InvalidRemoteRequestException;

    FriendRequestInfo respondFriendRequest(String userId, String requestId, boolean accept)
            throws RemoteException, InvalidRemoteRequestException, RequestExpiredException;

    void setRequestPaused(String userId, String requestId, boolean paused)
            throws RemoteException, InvalidRemoteRequestException;

    void removeFriend(String userId, String friendUserId)
            throws RemoteException, InvalidRemoteRequestException;

    void setPinned(String userId, String friendUserId, boolean pinned)
            throws RemoteException, InvalidRemoteRequestException;

    void sendMessage(ChatMessage message)
            throws RemoteException, InvalidRemoteRequestException;
}
