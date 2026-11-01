package iuh.fit.channelservice.client;

import java.util.Map;
import java.util.Set;

public final class TelegramReactions {

    private static final String VARIATION_SELECTOR = "️";

    private static final Set<String> ALLOWED = Set.of(
            "👍", "👎", "❤", "🔥", "🥰", "👏", "😁", "🤔", "🤯", "😱", "🤬", "😢", "🎉", "🤩", "🤮", "💩",
            "🙏", "👌", "🕊", "🤡", "🥱", "🥴", "😍", "🐳", "❤‍🔥", "🌚", "🌭", "💯", "🤣", "⚡", "🍌",
            "🏆", "💔", "🤨", "😐", "🍓", "🍾", "💋", "🖕", "😈", "😴", "😭", "🤓", "👻", "👨‍💻", "👀",
            "🎃", "🙈", "😇", "😨", "🤝", "✍", "🤗", "🫡", "🎅", "🎄", "☃", "💅", "🤪", "🗿", "🆒", "💘",
            "🙉", "🦄", "😘", "💊", "🙊", "😎", "👾", "🤷‍♂", "🤷", "🤷‍♀", "😡");

    private static final Map<String, String> ALIASES = Map.of(
            "😂", "🤣",
            "😮", "😱");

    private TelegramReactions() {
    }

    public static String normalize(String emoji) {
        if (emoji == null || emoji.isBlank()) {
            return null;
        }
        String stripped = emoji.trim().replace(VARIATION_SELECTOR, "");
        if (ALLOWED.contains(stripped)) {
            return stripped;
        }
        return ALIASES.get(stripped);
    }
}
