import { expect, it } from 'vitest'
import { readAnswer } from './research'

function stream(...pieces: string[]) {
  const bytes = new TextEncoder().encode(pieces.join(''))
  return new ReadableStream<Uint8Array>({
    start(c) {
      for (const byte of bytes) c.enqueue(Uint8Array.of(byte))
      c.close()
    },
  })
}

it('streams checked claims across arbitrary network and UTF-8 boundaries', async () => {
  const result: string[] = []
  const id = await readAnswer(
    stream('{"type":"claim","text":"Café [1]"}\n', '{"type":"done","conversationId":"chat"}\n'),
    (s) => result.push(s),
  )
  expect(result).toEqual(['Café [1]'])
  expect(id).toBe('chat')
})
it('does not treat a truncated response as completed', async () => {
  await expect(readAnswer(stream('{"type":"claim","text":"Partial"}\n'), () => {})).rejects.toThrow(
    /interrupted/,
  )
})
it('surfaces provider errors without making an answer', async () => {
  await expect(
    readAnswer(stream('{"type":"error","text":"Unavailable"}\n'), () => {}),
  ).rejects.toThrow('Unavailable')
})
