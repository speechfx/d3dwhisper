package littlejlib.d3dwhisper;

/** The compiled shaders on the open card, by number. */
final class Shaders {
	static final int MM = 0, MM_Q8 = 1, NORM = 2, NORM_IN_PLACE = 3, SCORES = 4, SOFT_MAX = 5, MIX = 6, CONV = 7, SUB1 = 8, SUB2 = 9, FLAT = 10, LSTM = 11, PREDICT = 12, JOINT = 13, STEP = 14, SPECTRUM = 15, BANDS = 16, LEVEL = 17, GATHER = 18, GATHER_MEL = 19, ADD = 20, LOUD = 21, DOTS = 22, ROW = 23, ROW_Q8 = 24, EMBED = 25, ONE = 26, LOGITS = 27, PICK = 28, UNPACK_HALF = 29, UNPACK_BYTE = 30;
	static final String[] NAMES = { "Mm", "MmQ8", "Norm", "NormInPlace", "Scores", "SoftMax", "Mix", "Conv", "Sub1", "Sub2", "Flat", "Lstm", "Predict", "Joint", "Step", "Spectrum", "Bands", "Level", "Gather", "GatherMel", "Add", "Loud", "Dots", "Row", "RowQ8", "Embed", "One", "Logits", "Pick", "UnpackHalf", "UnpackByte" };
	static final long[] made = new long[NAMES.length];
	private Shaders() {}

	private static void make(int which, String code, int size) { if (made[which] == 0) made[which] = Gpu.shader(code, size).toLong(); }
	static void load() {
		make(MM, Hlsl_Mm.CODE, Hlsl_Mm.SIZE);
		make(MM_Q8, Hlsl_MmQ8.CODE, Hlsl_MmQ8.SIZE);
		make(NORM, Hlsl_Norm.CODE, Hlsl_Norm.SIZE);
		make(NORM_IN_PLACE, Hlsl_NormInPlace.CODE, Hlsl_NormInPlace.SIZE);
		make(SCORES, Hlsl_Scores.CODE, Hlsl_Scores.SIZE);
		make(SOFT_MAX, Hlsl_SoftMax.CODE, Hlsl_SoftMax.SIZE);
		make(MIX, Hlsl_Mix.CODE, Hlsl_Mix.SIZE);
		make(CONV, Hlsl_Conv.CODE, Hlsl_Conv.SIZE);
		make(SUB1, Hlsl_Sub1.CODE, Hlsl_Sub1.SIZE);
		make(SUB2, Hlsl_Sub2.CODE, Hlsl_Sub2.SIZE);
		make(FLAT, Hlsl_Flat.CODE, Hlsl_Flat.SIZE);
		make(LSTM, Hlsl_Lstm.CODE, Hlsl_Lstm.SIZE);
		make(PREDICT, Hlsl_Predict.CODE, Hlsl_Predict.SIZE);
		make(JOINT, Hlsl_Joint.CODE, Hlsl_Joint.SIZE);
		make(STEP, Hlsl_Step.CODE, Hlsl_Step.SIZE);
		make(SPECTRUM, Hlsl_Spectrum.CODE, Hlsl_Spectrum.SIZE);
		make(BANDS, Hlsl_Bands.CODE, Hlsl_Bands.SIZE);
		make(LEVEL, Hlsl_Level.CODE, Hlsl_Level.SIZE);
		make(GATHER, Hlsl_Gather.CODE, Hlsl_Gather.SIZE);
		make(GATHER_MEL, Hlsl_GatherMel.CODE, Hlsl_GatherMel.SIZE);
		make(ADD, Hlsl_Add.CODE, Hlsl_Add.SIZE);
		make(LOUD, Hlsl_Loud.CODE, Hlsl_Loud.SIZE);
		make(DOTS, Hlsl_Dots.CODE, Hlsl_Dots.SIZE);
		make(ROW, Hlsl_Row.CODE, Hlsl_Row.SIZE);
		make(ROW_Q8, Hlsl_RowQ8.CODE, Hlsl_RowQ8.SIZE);
		make(EMBED, Hlsl_Embed.CODE, Hlsl_Embed.SIZE);
		make(ONE, Hlsl_One.CODE, Hlsl_One.SIZE);
		make(LOGITS, Hlsl_Logits.CODE, Hlsl_Logits.SIZE);
		make(PICK, Hlsl_Pick.CODE, Hlsl_Pick.SIZE);
		make(UNPACK_HALF, Hlsl_UnpackHalf.CODE, Hlsl_UnpackHalf.SIZE);
		make(UNPACK_BYTE, Hlsl_UnpackByte.CODE, Hlsl_UnpackByte.SIZE);

	}
}
