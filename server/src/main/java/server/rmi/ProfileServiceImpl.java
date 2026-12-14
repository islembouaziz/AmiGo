package server.rmi;

import common.dto.NicknameAvailabilityResult;
import common.dto.Profile;
import common.dto.RegistrationResult;
import common.exception.InvalidRemoteRequestException;
import common.remote.ProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Pattern;

/**
 * Implémentation RMI thread-safe du service de profil et d'enregistrement des pseudos.
 * Vérification stricte de l'unicité côté serveur.
 */
public final class ProfileServiceImpl implements ProfileService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ProfileServiceImpl.class);
    private static final Pattern NICKNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{3,18}$");

    private final ConcurrentMap<String, Profile> profilesByUserId = new ConcurrentHashMap<String, Profile>();
    private final ConcurrentMap<String, String> userIdByNicknameLower = new ConcurrentHashMap<String, String>();
    private final ConcurrentMap<String, String> tokensByUserId = new ConcurrentHashMap<String, String>();
    private final ConcurrentMap<String, String> userIdByToken = new ConcurrentHashMap<String, String>();
    private final Object registrationLock = new Object();

    @Override
    public RegistrationResult register(Profile profile) throws RemoteException, InvalidRemoteRequestException {
        if (profile == null) {
            throw new InvalidRemoteRequestException("Le profil est obligatoire.");
        }
        String nickname = profile.getNickname();
        validateNickname(nickname);
        if (profile.getFirstName() == null || profile.getFirstName().trim().length() < 2) {
            throw new InvalidRemoteRequestException("Le prénom doit comporter au moins 2 caractères.");
        }
        if (profile.getLastName() == null || profile.getLastName().trim().length() < 2) {
            throw new InvalidRemoteRequestException("Le nom doit comporter au moins 2 caractères.");
        }

        if (profile.getFirstName().trim().length() > 24 || profile.getLastName().trim().length() > 24)
            throw new InvalidRemoteRequestException("Le nom et le prénom sont limités à 24 caractères.");
        if (profile.getTags().size() > 6) throw new InvalidRemoteRequestException("Choisis au maximum 6 centres d’intérêt.");
        for (String tag : profile.getTags()) {
            if (tag == null || tag.trim().isEmpty() || tag.length() > 32)
                throw new InvalidRemoteRequestException("Centre d’intérêt invalide.");
        }
        String normalizedNick = nickname.trim().toLowerCase(Locale.ROOT);
        synchronized (registrationLock) {
            if (userIdByNicknameLower.containsKey(normalizedNick)) {
                List<String> suggestions = generateSuggestions(nickname.trim());
                LOGGER.info("Enregistrement refusé : pseudo déjà utilisé '{}'", nickname);
                return RegistrationResult.nicknameTaken(suggestions);
            }

            String userId = "usr-" + UUID.randomUUID().toString().substring(0, 8);
            String token = "tok-" + UUID.randomUUID().toString();
            Profile savedProfile = new Profile(userId, profile.getNickname().trim(),
                    profile.getFirstName().trim(), profile.getLastName().trim(), profile.getTags());

            userIdByNicknameLower.put(normalizedNick, userId);
            profilesByUserId.put(userId, savedProfile);
            tokensByUserId.put(userId, token);
            userIdByToken.put(token, userId);

            LOGGER.info("Nouvel utilisateur enregistré : {} ({})", savedProfile.getNickname(), userId);
            return RegistrationResult.created(userId, token);
        }
    }

    @Override
    public NicknameAvailabilityResult checkNickname(String nickname)
            throws RemoteException, InvalidRemoteRequestException {
        validateNickname(nickname);
        String normalized = nickname.trim().toLowerCase(Locale.ROOT);
        boolean available = !userIdByNicknameLower.containsKey(normalized);
        List<String> suggestions = available ? Collections.<String>emptyList() : generateSuggestions(nickname.trim());
        return new NicknameAvailabilityResult(available, suggestions);
    }

    public Profile getProfile(String userId) {
        return userId == null ? null : profilesByUserId.get(userId.trim());
    }

    public boolean validateToken(String userId, String token) {
        if (userId == null || token == null) {
            return false;
        }
        String expected = tokensByUserId.get(userId.trim());
        return expected != null && expected.equals(token.trim());
    }

    @Override
    public String getUserIdByToken(String token) throws RemoteException {
        return token == null ? null : userIdByToken.get(token.trim());
    }

    private List<String> generateSuggestions(String base) {
        List<String> list = new ArrayList<String>();
        for (int i = 1; i <= 3; i++) {
            String candidate = base.substring(0, Math.min(base.length(), 17)) + i;
            if (!userIdByNicknameLower.containsKey(candidate.toLowerCase())) {
                list.add(candidate);
            }
        }
        if (list.size() < 3) {
            String candidate = base.substring(0, Math.min(base.length(), 14)) + "_dev";
            if (!userIdByNicknameLower.containsKey(candidate.toLowerCase())) {
                list.add(candidate);
            }
        }
        return list;
    }

    private static void validateNickname(String nickname) throws InvalidRemoteRequestException {
        if (nickname == null || !NICKNAME_PATTERN.matcher(nickname.trim()).matches()) {
            throw new InvalidRemoteRequestException(
                    "Le pseudo doit comporter entre 3 et 18 caractères alphanumériques (. _ - acceptés).");
        }
    }
}
