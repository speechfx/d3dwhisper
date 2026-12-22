package littlejlib.d3dwhisper;

/** A piece of what was said and when, in milliseconds. A leading space belongs to the text. */
record Piece(String text, int from, int to) { }
