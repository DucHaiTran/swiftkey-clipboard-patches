package app.morphe.extension.swiftkey;

/** Language ids used by SwiftKey's translator (Microsoft), mapped for Android speech recognition. */
final class VoiceTranslator {
    private VoiceTranslator() {}

    static String googleCode(String id) {
        switch (id) {
            case "zh-Hans": return "zh-CN";
            case "zh-Hant": return "zh-TW";
            case "yue": return "yue-Hant-HK";
            case "sr-Cyrl": case "sr-Latn": return "sr";
            case "fil": return "fil-PH";
            case "he": return "he-IL";
            default: return id;
        }
    }
}
