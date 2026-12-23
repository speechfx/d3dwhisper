import module java.base;

/** Word error rate and speed of runs over LibriSpeech, normalized as parakeet.cpp's bench does. Lines: file, samples, microseconds, text. With --against the runs are also compared with another run's words. */
class Score {
	record Line(String id, double seconds, double took, String said) { }

	static List<String> words(String s) { return Arrays.stream(Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}\\s]", " ").strip().split("\\s+")).filter(w -> !w.isEmpty()).toList(); }
	static int distance(List<String> a, List<String> b) {
		var row = IntStream.rangeClosed(0, b.size()).toArray();
		for (int i = 1; i <= a.size(); i++) {
			int corner = row[0]; row[0] = i;
			for (int j = 1; j <= b.size(); j++) { int up = row[j]; row[j] = Math.min(Math.min(row[j - 1], up) + 1, corner + (a.get(i - 1).equals(b.get(j - 1)) ? 0 : 1)); corner = up; }
		}
		return row[b.size()];
	}
	static Map<String, Line> run(String file) throws IOException {
		var r = new TreeMap<String, Line>();
		for (var l : Files.readAllLines(Path.of(file))) {
			var p = l.split("\t", -1); if (p.length < 4) continue; var id = Path.of(p[0]).getFileName().toString().replaceFirst("\\.\\w+$", "");
			// jinfer's dump gives seconds with a point, ours samples and microseconds
			r.put(id, p[1].contains(".") ? new Line(id, Double.parseDouble(p[1]), Double.parseDouble(p[2]), p[3]) : new Line(id, Long.parseLong(p[1]) / 16000.0, Long.parseLong(p[2]) / 1e6, p[3]));
		}
		return r;
	}
	public static void main(String[] args) throws IOException {
		var truth = new HashMap<String, String>(); Map<String, Line> other = null; int skip = 0; var runs = new ArrayList<String>();
		for (int i = 1; i < args.length; i++) if (args[i].equals("--against")) other = run(args[++i]); else if (args[i].equals("--skip")) skip = Integer.parseInt(args[++i]); else runs.add(args[i]);
		try (var files = Files.walk(Path.of(args[0]))) { for (var f : files.filter(p -> p.toString().endsWith(".trans.txt")).toList()) for (var l : Files.readAllLines(f)) truth.put(l.substring(0, l.indexOf(' ')), l.substring(l.indexOf(' ') + 1)); }
		for (var name : runs) {
			var lines = run(name).values().stream().skip(skip).toList(); int wrong = 0, all = 0, differs = 0, others = 0;
			for (var l : lines) {
				var t = words(truth.get(l.id)); wrong += distance(t, words(l.said)); all += t.size();
				if (other != null && other.containsKey(l.id)) { var o = words(other.get(l.id).said); differs += distance(o, words(l.said)); others += o.size(); }
			}
			double heard = lines.stream().mapToDouble(Line::seconds).sum(), took = lines.stream().mapToDouble(Line::took).sum();
			System.out.printf("%-34s %3d files %5.0f s  WER %5.2f%%  %6.2f s = %6.1f x real time%s%n", Path.of(name).getFileName(), lines.size(), heard, 100.0 * wrong / all, took, heard / took, others == 0 ? "" : "  differs from the other run in %.2f%% of its words".formatted(100.0 * differs / others));
		}
	}
}
