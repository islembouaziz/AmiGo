import common.dto.*;
import common.exception.InvalidRemoteRequestException;
import server.rmi.*;
import java.util.*;

/** Dependency-free regressions; run with scripts/check-java.ps1. */
public final class RegressionTests {
    interface Action { void run() throws Exception; }
    private static int assertions;
    private static void check(boolean condition, String message) {
        assertions++; if (!condition) throw new AssertionError(message);
    }
    private static void rejected(Action action, String message) throws Exception {
        try { action.run(); } catch (InvalidRemoteRequestException expected) { assertions++; return; }
        throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        ProfileServiceImpl profiles = new ProfileServiceImpl();
        String a = profiles.register(new Profile("alpha", "Alice", "Alpha", Arrays.asList("code"))).getUserId();
        String b = profiles.register(new Profile("bravo", "Bobby", "Bravo", Arrays.asList("code"))).getUserId();
        String c = profiles.register(new Profile("charlie", "Clara", "Charlie", Collections.emptyList())).getUserId();
        String longNick = "abcdefghijklmnopqr";
        profiles.register(new Profile(longNick, "Long", "Nickname", Collections.emptyList()));
        for (String suggestion : profiles.checkNickname(longNick).getSuggestions()) {
            check(suggestion.length() <= 18, "Nickname suggestion exceeded input limit");
            check(profiles.checkNickname(suggestion).isAvailable(), "Suggestion unavailable");
        }
        rejected(() -> profiles.register(new Profile("badname", "LongLongLongLongLongLongLong", "Name", Collections.emptyList())), "Long first name accepted");
        check(profiles.getUserIdByToken("invalid") == null, "Invalid token resolved");
        MatchmakingServiceImpl matches = new MatchmakingServiceImpl(profiles);
        matches.findStranger(a, MatchMode.CHAT);
        matches.findStranger(a, MatchMode.VIDEO);
        check(matches.findStranger(b, MatchMode.CHAT).getStatus() == MatchResult.Status.WAITING, "Changing mode left a ghost entry");
        matches.skip(a); matches.skip(b);
        matches.findStranger(a, MatchMode.CHAT);
        matches.findStranger(a, MatchMode.CHAT);
        MatchResult match = matches.findStranger(b, MatchMode.CHAT);
        check(match.getStatus() == MatchResult.Status.MATCHED, "Users did not match");
        check(matches.findStranger(c, MatchMode.CHAT).getStatus() == MatchResult.Status.WAITING, "Repeated search caused duplicate match");
        FriendServiceImpl friends = new FriendServiceImpl(profiles, matches);
        FriendRequestInfo request = friends.sendFriendRequest(a, match.getSessionId());
        rejected(() -> friends.respondFriendRequest(c, request.getRequestId(), true), "Non-recipient accepted a request");
        rejected(() -> friends.respondFriendRequest(a, request.getRequestId(), true), "Sender accepted their own request");
        rejected(() -> friends.setRequestPaused(c, request.getRequestId(), true), "Non-recipient paused a request");
        friends.setRequestPaused(b, request.getRequestId(), true);
        friends.setRequestPaused(b, request.getRequestId(), true);
        check(friends.getRequest(request.getRequestId()).isPaused(), "Pause did not persist");
        friends.respondFriendRequest(b, request.getRequestId(), true);
        rejected(() -> friends.respondFriendRequest(b, request.getRequestId(), false), "A handled request was replayed");
        check(friends.getFriends(a).size() == 1 && friends.getFriends(b).size() == 1, "Friendship not reciprocal");
        rejected(() -> friends.getMessages(c, a), "Non-friend read conversation");
        rejected(() -> friends.sendMessage(new ChatMessage("bad", c, a, MessageScope.FRIEND, "hi", 1)), "Non-friend sent message");
        rejected(() -> friends.sendMessage(new ChatMessage("empty", a, b, MessageScope.FRIEND, "  ", 1)), "Empty message accepted");
        friends.sendMessage(new ChatMessage("valid", a, b, MessageScope.FRIEND, "hello", 2));
        check(friends.getFriends(b).get(0).getUnreadCount() == 1, "Unread count missing");
        check(friends.getMessages(b, a).size() == 1, "Message not saved");
        check(friends.getFriends(b).get(0).getUnreadCount() == 0, "Read marker not updated");
        friends.removeFriend(a, b);
        rejected(() -> friends.sendMessage(new ChatMessage("removed", a, b, MessageScope.FRIEND, "hi", 3)), "Removed friend sent message");
        matches.skip(a);
        check(matches.getMatch(b) == null, "Leaving did not release partner");
        matches.skip(c);
        check(matches.findStranger(b, MatchMode.CHAT).getStatus() == MatchResult.Status.WAITING, "Cancelled user stayed in queue");
        System.out.println("PASS: " + assertions + " Java regression assertions.");
    }
}
