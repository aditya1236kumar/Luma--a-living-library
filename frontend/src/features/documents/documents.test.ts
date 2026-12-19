import { it, expect } from 'vitest'
import { explanation, validateFile } from './documents'

it('checks the advertised byte limit and supported names', () => {
  expect(validateFile({ name: 'Essay.PDF', size: 100 }, 100)).toBe('')
  expect(validateFile({ name: 'draft.txt', size: 101 }, 100)).toMatch(/limit/)
  expect(validateFile({ name: 'draft.txt', size: 0 }, 100)).toMatch(/empty/)
  for (const name of ['../draft.txt', 'draft.pdf.exe', 'audio.mp3', '.txt'])
    expect(validateFile({ name, size: 2 }, 100)).not.toBe('')
})
it('distinguishes a scan from a protected or damaged document', () => {
  expect(explanation({ status: 'OCR_REQUIRED' })).toContain('OCR')
  expect(explanation({ status: 'FAILED', failure: 'PASSWORD_PROTECTED' })).toContain('unlocked')
  expect(explanation({ status: 'FAILED', failure: 'CORRUPT_PDF' })).toContain('fresh PDF')
  expect(explanation({ status: 'PENDING', failure: 'PROCESSING_ERROR' })).toContain('automatically')
  expect(explanation({ status: 'READY' })).toBe('')
})
