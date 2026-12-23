import { expect, test } from '@playwright/test'

for (const [width, columns] of [
  [390, 2],
  [820, 4],
  [1440, 6],
]) {
  test(`home starts only the first row before the catalog arrives at ${width}px`, async ({
    page,
  }) => {
    await page.setViewportSize({ width, height: 900 })
    await page.route('**/api/v1/auth/session', (route) =>
      route.fulfill({ json: { user: null, google: false } }),
    )
    let release!: () => void
    const gate = new Promise<void>((resolve) => (release = resolve))
    await page.route('**/catalog.json', async (route) => {
      await gate
      await route.continue()
    })
    const requests: string[] = []
    page.on('request', (request) => {
      const path = new URL(request.url()).pathname
      if (path.startsWith('/covers/')) requests.push(path)
    })
    await page.goto('/', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText('Loading books')).toBeAttached()
    await expect.poll(() => requests.length).toBe(columns)
    const early = [...requests].sort()
    release()

    const rail = page.locator('.rail')
    const firstRow = rail.locator('img[loading="eager"]')
    await expect(firstRow).toHaveCount(columns)
    await expect(rail.locator('img').nth(columns)).toHaveAttribute('loading', 'lazy')
    const rendered = await firstRow.evaluateAll(async (images: HTMLImageElement[]) => {
      await Promise.all(images.map((image) => image.decode()))
      return images.map((image) => new URL(image.src).pathname).sort()
    })
    expect(rendered).toEqual(early)
    expect(requests.filter((path) => early.includes(path)).sort()).toEqual(early)
  })
}
