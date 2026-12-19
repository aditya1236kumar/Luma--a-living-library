import { expect, it } from 'vitest'
import { QueryClient } from '@tanstack/react-query'
import { optimistic, payload } from './library'

it('sends paused progress without catalog metadata', () => {
  expect(
    payload({
      shelf: 'On Hold',
      progress: 37,
      currentPage: 37,
      totalPages: 100,
      favorite: true,
      version: 2,
    }),
  ).toEqual({
    status: 'ON_HOLD',
    percent: 37,
    currentPage: 37,
    totalPages: 100,
    favorite: true,
    version: 2,
  })
})
it('restores the previous cached library after a failed optimistic edit', async () => {
  const client = new QueryClient()
  const key = ['private', 'one', 'library']
  client.setQueryData(key, ['old'])
  await expect(
    optimistic(
      client,
      key,
      () => ['new'],
      async () => {
        expect(client.getQueryData(key)).toEqual(['new'])
        throw Error('conflict')
      },
    ),
  ).rejects.toThrow('conflict')
  expect(client.getQueryData(key)).toEqual(['old'])
})
it('does not restore private data after logout during a failed save', async () => {
  const client = new QueryClient()
  const key = ['private', 'one', 'library']
  client.setQueryData(key, ['old'])
  await expect(
    optimistic(
      client,
      key,
      () => [],
      async () => {
        client.clear()
        throw Error('expired')
      },
    ),
  ).rejects.toThrow('expired')
  expect(client.getQueryData(key)).toBeUndefined()
})
