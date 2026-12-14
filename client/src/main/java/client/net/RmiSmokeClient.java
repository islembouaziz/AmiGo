package client.net;

import common.dto.MatchRequest;
import common.dto.MatchResponse;

import java.util.Collections;

/** Petit client de diagnostic pour verifier l'appel RMI. */
public final class RmiSmokeClient {
    private RmiSmokeClient() {
        // Classe lancee uniquement depuis main.
    }

    public static void main(String[] args) throws Exception {
        RmiClient client = new RmiClient();
        try {
            client.connect();
            MatchResponse result = client.getMatchmakingService().requestMatch(
                    new MatchRequest("smoke-" + System.currentTimeMillis(),
                            Collections.<String, String>emptyMap()));
            System.out.println("RMI OK: " + result.getStatus());
        } finally {
            client.disconnect();
        }
    }
}