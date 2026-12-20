import { test, expect, type Page } from '@playwright/test'
import { readFile } from 'node:fs/promises'
import { join } from 'node:path'
import { createRequire } from 'node:module'
import { randomUUID } from 'node:crypto'
import type { AxeResults } from 'axe-core'

const axePath = createRequire(import.meta.url).resolve('axe-core/axe.min.js')
const origin = 'http://127.0.0.1:4174'
const inbox = process.env.LUMA_TEST_INBOX
if (!inbox) throw Error('Run BrowserJourneyTest with -Dluma.browser=true')

async function checkLayout(page: Page) {
  await page.evaluate(() => document.fonts.ready)
  await expect
    .poll(() => page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth))
    .toBeLessThanOrEqual(1)
}

async function accessibility(page: Page) {
  await checkLayout(page)
  await page.addScriptTag({ path: axePath })
  const issues = await page.evaluate(async () => {
    const { violations } = await (
      window as unknown as { axe: { run: () => Promise<AxeResults> } }
    ).axe.run()
    return violations.map((v) => ({ rule: v.id, targets: v.nodes.map((n) => n.target) }))
  })
  expect.soft(issues, new URL(page.url()).pathname).toEqual([])
}

test.beforeEach(async ({ page }) => {
  await page.route('**/*', (route) =>
    route
      .request()
      .url()
      .startsWith(origin + '/')
      ? route.continue()
      : route.abort(),
  )
})

test('keyboard search, theme contrast and responsive home', async ({ page }) => {
  await page.goto('/')
  const search = page.getByRole('searchbox')
  await expect(page.locator('.book-card').first()).toBeVisible()
  for (const width of [360, 768, 1366]) {
    await page.setViewportSize({ width, height: 844 })
    await checkLayout(page)
  }
  await accessibility(page)
  await page.getByRole('button', { name: 'Switch to dark theme' }).click()
  await page.setViewportSize({ width: 360, height: 844 })
  await accessibility(page)
  await search.focus()
  await search.pressSequentially('Orchard')
  await expect(page.getByText('Open Library suggestions', { exact: false })).toBeVisible()
  await search.press('Escape')
  await expect(page.locator('.lookup-menu')).toHaveCount(0)
  await expect(search).toBeFocused()
  await page.goto('/collection/')
  await expect(page.getByRole('heading', { name: 'Curated books' })).toBeVisible()
  await accessibility(page)
})

test('registered reader can persist progress, ask about an upload, verify a citation and sign out', async ({
  page,
}) => {
  const email = randomUUID() + '@example.invalid'
  const password = randomUUID()
  const errors: string[] = []
  page.on('pageerror', (err) => errors.push(err.name))
  const button = (name: string) => page.getByRole('button', { name, exact: true })
  const fill = (name: string, value: string) => page.locator('input[name=' + name + ']').fill(value)
  const follow = async (name: string, path: string) => {
    let link = ''
    await expect
      .poll(async () => {
        link = await readFile(join(inbox!, name), 'utf8').catch(() => '')
        return link.startsWith(origin + path + '#token=')
      })
      .toBe(true)
    await page.goto(link)
    await expect.poll(() => new URL(page.url()).hash.length).toBe(0)
  }
  const login = async () => {
    await page.goto('/login')
    await fill('email', email)
    await fill('password', password)
    await button('Sign in').click()
    await expect(page.getByText(email, { exact: true })).toBeVisible()
    expect(await page.evaluate(() => document.cookie.includes('LUMA_SESSION'))).toBe(false)
  }

  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('/register')
  await fill('email', email)
  await accessibility(page)
  await button('Send verification link').click()
  await follow('verification', '/verify')
  await fill('displayName', 'QA Reader')
  await fill('password', password)
  await button('Verify and create account').click()
  await expect(page.getByText(/Your email is verified/)).toBeVisible()
  await login()

  await page.goto('/')
  const search = page.getByRole('searchbox')
  await search.fill('Orchard')
  await search.press('Enter')
  const add = button('Add to library · Orchard Survey')
  await expect(add).toBeEnabled()
  await expect(page.getByRole('heading', { level: 2, name: 'Search results' })).toHaveCount(1)
  await accessibility(page)
  await add.click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Reading status').selectOption({ label: 'Want to Read' })
  await dialog.getByLabel('Favorites').check()
  await dialog.getByRole('button', { name: 'Add to library', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  await page.goto('/library')
  const edit = button('Edit reading details · Orchard Survey')
  await edit.click()
  await expect(dialog.getByLabel('Favorites')).toBeChecked()
  await dialog.getByLabel('Reading status').selectOption({ label: 'Currently Reading' })
  await dialog.getByLabel('Total pages').fill('200')
  await dialog.getByLabel('Current page').fill('50')
  await expect(dialog.getByRole('slider')).toHaveValue('25')
  await button('Save changes').click()
  await expect(dialog).toHaveCount(0)
  await page.reload()
  await edit.click()
  await expect(dialog.getByLabel('Current page')).toHaveValue('50')
  await expect(dialog.getByRole('slider')).toHaveValue('25')
  await page.keyboard.press('Escape')
  await expect(edit).toBeFocused()
  await accessibility(page)

  const passage = 'Rowan counted 47 heron nests at Alder Marsh in May.'
  await page.goto('/documents')
  await page
    .locator('input[type=file]')
    .setInputFiles({ name: 'survey.txt', mimeType: 'text/plain', buffer: Buffer.from(passage) })
  await page.locator('select[name=rights]').selectOption('OWNED')
  await button('Upload').click()
  await expect(page.getByText('Ready', { exact: true })).toBeVisible({ timeout: 40000 })
  await accessibility(page)
  await page.goto('/ask')
  await page.locator('.source-pick input').check({ timeout: 40000 })
  await page
    .locator('.research-form textarea')
    .fill('How many heron nests did Rowan count at Alder Marsh?')
  await button('Ask Luma').click()
  await expect(page.locator('.answer-turn')).toContainText('47 heron nests')
  await accessibility(page)
  await page.setViewportSize({ width: 1280, height: 900 })
  await page.reload()
  await page.locator('.chat-link').first().click()
  await page.locator('.source-chip').click()
  await expect(dialog).toContainText('survey.txt · Page 1')
  await expect(dialog.locator('.passage')).toHaveText(passage)
  await checkLayout(page)
  await button('Close dialog').click()
  await page.goto('/documents')
  await button('Delete survey.txt').click()
  await button('Delete document').click()
  await expect(page.getByText('No documents yet', { exact: true })).toBeVisible()
  await page.goto('/ask')
  await expect(page.getByText('No conversations here yet.', { exact: true })).toBeVisible()

  await page.goto('/profile')
  await button('Sign out').click()
  await expect(page).toHaveURL('/')
  await page.goto('/documents')
  await expect(page).toHaveURL(/\/login/)
  await login()
  await button('Delete account').click()
  await button('Send deletion link').click()
  await follow('deletion', '/delete-account')
  await button('Permanently delete account').click()
  await expect(page).toHaveURL('/')
  expect(errors).toEqual([])
})
