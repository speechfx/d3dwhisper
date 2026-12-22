package littlejlib.d3dwhisper;

import java.util.*;

/** Words joined to lines for reading along: a line ends with its sentence, at a pause, or when it is long. */
final class Lines {
	static final int LONG = 80, TOO_LONG = 120, PAUSE = 1000;
	private Lines() {}

	static List<Piece> of(List<Piece> pieces) {
		var r = new ArrayList<Piece>(); var text = new StringBuilder(); int from = 0, to = 0; var ended = false;
		for (var p : pieces) {
			var word = p.text().startsWith(" ");
			if (text.length() > 0 && word && (ended || p.from() - to > PAUSE || text.length() > LONG && endsPart(text) || text.length() > TOO_LONG)) { r.add(new Piece(text.toString(), from, to)); text = new StringBuilder(); }
			if (text.length() == 0) from = p.from();
			text.append(p.text()); to = p.to(); var last = text.charAt(text.length() - 1); ended = last == '.' || last == '?' || last == '!';
		}
		if (text.length() > 0) r.add(new Piece(text.toString(), from, to));
		return r;
	}
	private static boolean endsPart(StringBuilder text) { var c = text.charAt(text.length() - 1); return c == ',' || c == ';' || c == ':'; }

	private static void digits(StringBuilder b, int n, int count) { for (int d = count == 3 ? 100 : 10; d > 0; d /= 10) b.append((char) ('0' + n / d % 10)); }
	static String time(int millis, char point) {
		var b = new StringBuilder(); digits(b, millis / 3600000, 2); b.append(':'); digits(b, millis / 60000 % 60, 2); b.append(':'); digits(b, millis / 1000 % 60, 2); b.append(point); digits(b, millis % 1000, 3); return b.toString();
	}
	static String subtitles(List<Piece> lines) {
		var b = new StringBuilder(); int n = 1;
		for (var l : lines) b.append(n++).append('\n').append(time(l.from(), ',')).append(" --> ").append(time(l.to(), ',')).append('\n').append(l.text().strip()).append("\n\n");
		return b.toString();
	}
}
