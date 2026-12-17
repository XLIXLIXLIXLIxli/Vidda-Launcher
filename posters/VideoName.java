package ru.vida.launcher;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared parsing for disk tiles and TMDB searches. */
final class VideoName {
    private static final Pattern EPISODE = Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}])(?:s(\\d{1,2}) *e(\\d{1,4})|(\\d{1,2})x(\\d{1,3})|(?:серия|episode|ep) *(\\d+))(?![\\p{L}\\p{N}])");
    private static final Pattern YEAR = Pattern.compile("(?<![\\p{L}\\p{N}])(19[2-9]\\d|20[0-3]\\d)(?![\\p{L}\\p{N}])");
    private static final Pattern TAGS = Pattern.compile("\\[[^\\]]*\\]");
    private static final Pattern SEPARATORS = Pattern.compile("[._()]+");
    private static final Pattern TECHNICAL = Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}])(?:2160p|1080[pi]|720p|480p|4k|hdr|web[- ]?dl|webrip|bdrip|bluray|dvdrip|x26[45]|season|сезон)(?![\\p{L}\\p{N}]).*");
    private static final Pattern TRAILING_NUMBER = Pattern.compile(" +(?:- +)?\\d{1,3} *$");
    private static final Pattern TRAILING_SPACE = Pattern.compile("[ -]+$");
    private static final Pattern SPACES = Pattern.compile(" +");
    private static final Pattern LETTER = Pattern.compile("\\p{L}");

    final String title;
    final String year;
    private final String season;
    private final String number;

    VideoName(String fileName, String folder) {
        this(fileName, folder, false);
    }

    private VideoName(String fileName, String folder, boolean tile) {
        String raw = fileName.replace('.', ' ').replace('_', ' ');
        Matcher match = EPISODE.matcher(raw);
        if (match.find()) {
            String seasonText = match.group(1) != null ? match.group(1) : match.group(3);
            season = seasonText == null ? "" : String.valueOf(Integer.parseInt(seasonText));
            String digits = match.group(2);
            if (digits == null) digits = match.group(4);
            number = digits == null ? match.group(5) : digits;
            raw = raw.substring(0, match.start());
        } else {
            season = "";
            number = "";
        }
        if (tile) {
            title = number.isEmpty() ? fileName : clean(raw);
            year = "";
            return;
        }
        Matcher date = YEAR.matcher(raw);
        if (date.find() && date.start() > 0) {
            year = date.group();
            raw = raw.substring(0, date.start());
        } else {
            year = "";
        }
        String name = clean(raw);
        if (!LETTER.matcher(name).find() && folder != null) name = clean(new File(folder).getName());
        title = name;
    }

    private static String clean(String text) {
        text = TAGS.matcher(text).replaceAll(" ");
        text = SEPARATORS.matcher(text).replaceAll(" ");
        text = TECHNICAL.matcher(text).replaceFirst("");
        text = TRAILING_NUMBER.matcher(text).replaceFirst("");
        text = TRAILING_SPACE.matcher(text).replaceFirst("");
        return SPACES.matcher(text.trim()).replaceAll(" ");
    }

    boolean searchable() {
        return title.length() >= 2 && title.length() <= 100 && !title.contains("/")
                && LETTER.matcher(title).find();
    }

    String detail() {
        if (number.isEmpty()) return "";
        int first = 0;
        while (first + 1 < number.length() && number.charAt(first) == '0') first++;
        String prefix = season.isEmpty() ? "" : "С" + season + " · ";
        return prefix + "Серия " + number.substring(first);
    }

    static String tileTitle(String file) {
        VideoName video = new VideoName(file, null, true);
        if (video.number.isEmpty()) return file;
        String prefix = video.season.isEmpty() ? "Серия " + video.number : video.season + "×" + video.number;
        return video.title.isEmpty() ? prefix : prefix + "  " + video.title;
    }
}
