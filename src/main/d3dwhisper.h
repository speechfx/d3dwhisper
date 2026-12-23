/* d3dwhisper.dll, speech to text. Texts are UTF-8 with a 0 at the end. Use it from one thread at a time. */
#ifndef D3DWHISPER_H
#define D3DWHISPER_H
#ifdef __cplusplus
extern "C" {
#endif
/* Loads a model. gpu: part of the name of a graphics card, or NULL. language: such as "en" for Whisper models, or NULL.
   threads: -1 for the graphics card, 0 for the processor with a thread for each core, or how many threads.
   Returns 0 when it is ready; else 1, and d3dw_answer() says why. */
int d3dw_open(const char *model, const char *gpu, const char *language, int threads);
/* What is said in 16 kHz mono sound. Returns 0 when it went well; d3dw_answer() then holds a line for each sentence:
   begin and end in milliseconds and the text, separated by tabs. */
int d3dw_transcribe(const float *samples, int count);
/* The result or the error of the last call. It stays until the next one. */
const char *d3dw_answer(void);
#ifdef __cplusplus
}
#endif
#endif
