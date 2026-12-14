package common.remote;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/** Contrat RMI du service de gestion des amis. */
public interface FriendRemote extends Remote {
    boolean addFriend(String userId, String friendId) throws RemoteException;
    boolean removeFriend(String userId, String friendId) throws RemoteException;
    List<String> listFriends(String userId) throws RemoteException;
}