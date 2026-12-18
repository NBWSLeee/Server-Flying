package top.yukinosuki.serverflying;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;

public final class Messages {
    private static final String PREFIX = "serverflying.";
    private static final String DEFAULT_LANGUAGE = "en_us";
    private static final Map<String, Map<String, String>> LANGUAGES = loadLanguages();
    private static final Map<String, String> ENGLISH = LANGUAGES.get(DEFAULT_LANGUAGE);

    private Messages() {
    }

    static Component message(String key, Object... arguments) {
        String fullKey = PREFIX + key;
        return Component.translatableWithFallback(fullKey, ENGLISH.getOrDefault(fullKey, fullKey), arguments);
    }

    static CommandSyntaxException error(String key, Object... arguments) {
        return new SimpleCommandExceptionType(message("error." + key, arguments)).create();
    }

    static Set<String> supportedLanguages() {
        return LANGUAGES.keySet();
    }

    static String serverLanguage() {
        FlyConfig config = ServerFlying.config();
        String override = supportedLanguage(config == null ? null : config.serverLanguage());
        return override == null ? DEFAULT_LANGUAGE : override;
    }

    static String playerLanguage(ServerPlayer player) {
        FlyConfig config = ServerFlying.config();
        String override = supportedLanguage(config == null ? null : config.playerLanguage(player.getUUID()));
        if (override != null) {
            return override;
        }
        String locale = supportedLanguage(player.clientInformation().language());
        return locale == null ? DEFAULT_LANGUAGE : locale;
    }

    private static String supportedLanguage(String language) {
        if (language == null) {
            return null;
        }
        String locale = language.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        if (LANGUAGES.containsKey(locale)) {
            return locale;
        }
        locale = switch (locale) {
            case "zh", "zh_sg" -> "zh_cn";
            case "zh_mo" -> "zh_hk";
            case "ja" -> "ja_jp";
            case "ko" -> "ko_kr";
            default -> locale;
        };
        return LANGUAGES.containsKey(locale) ? locale : null;
    }

    private static Map<String, Map<String, String>> loadLanguages() {
        String path = "/serverflying/lang/locales.properties";
        try (InputStream input = Messages.class.getResourceAsStream(path)) {
            if (input == null) {
                throw new IllegalStateException("Missing language index " + path);
            }
            Properties index = new Properties();
            index.load(new InputStreamReader(input, StandardCharsets.UTF_8));
            Map<String, Map<String, String>> languages = new LinkedHashMap<>();
            Map<String, Map<String, String>> catalogs = new HashMap<>();
            for (String locale : index.stringPropertyNames().stream().sorted().toList()) {
                languages.put(locale, catalogs.computeIfAbsent(index.getProperty(locale), Messages::load));
            }
            return Collections.unmodifiableMap(languages);
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not load " + path, exception);
        }
    }

    public static Component localizeForPlayer(Component message, ServerPlayer player) {
        return localize(message, LANGUAGES.get(playerLanguage(player)));
    }

    public static Component localizeForServer(Component message) {
        return localize(message, LANGUAGES.get(serverLanguage()));
    }

    private static Component localize(Component original, Map<String, String> translations) {
        MutableComponent translated = null;
        if (original.getContents() instanceof TranslatableContents contents) {
            translated = localizeContents(contents, translations);
        }
        List<Component> siblings = original.getSiblings();
        for (int i = 0; i < siblings.size(); i++) {
            Component sibling = siblings.get(i);
            Component localized = localize(sibling, translations);
            if (translated == null && localized != sibling) {
                translated = original.plainCopy();
                siblings.subList(0, i).forEach(translated::append);
            }
            if (translated != null) {
                translated.append(localized);
            }
        }
        return translated == null ? original : translated.setStyle(original.getStyle());
    }

    private static MutableComponent localizeContents(TranslatableContents contents, Map<String, String> translations) {
        String key = contents.getKey();
        String english = ENGLISH.get(key);
        Object[] args = contents.getArgs();
        if (english != null) {
            Object[] localized = args.clone();
            for (int i = 0; i < args.length; i++) {
                if (args[i] instanceof Component child) {
                    localized[i] = localize(child, translations).getString();
                }
            }
            return Component.literal(String.format(Locale.ROOT, translations.getOrDefault(key, english), localized));
        }

        // Vanilla wraps administrative feedback in a translated component of its own.
        Object[] localized = null;
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof Component child) {
                Component replacement = localize(child, translations);
                if (replacement != child) {
                    if (localized == null) {
                        localized = args.clone();
                    }
                    localized[i] = replacement;
                }
            }
        }
        return localized == null ? null : Component.translatableWithFallback(key, contents.getFallback(), localized);
    }

    private static Map<String, String> load(String locale) {
        String path = "/serverflying/lang/" + locale + ".json";
        try (InputStream input = Messages.class.getResourceAsStream(path)) {
            if (input == null) {
                throw new IllegalStateException("Missing language resource " + path);
            }
            Map<String, String> translations = new HashMap<>();
            Language.loadFromJson(input, translations::put);
            return Map.copyOf(translations);
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not load " + path, exception);
        }
    }
}
