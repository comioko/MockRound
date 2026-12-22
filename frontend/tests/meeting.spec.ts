import { expect, test, type Page } from '@playwright/test'
import { register, checkWidth } from './student-helpers'

// Chromium supplies both devices. No hardware or paid service is used by this suite.
test.use({
  launchOptions: {
    args: [
      '--use-fake-device-for-media-stream',
      '--use-fake-ui-for-media-stream',
      '--autoplay-policy=no-user-gesture-required'
    ]
  }
})

const button = (page: Page, name: string | RegExp) => page.getByRole('button', { name, exact: true })
const stage = (page: Page) => page.locator('.meeting-stage')
const preview = (page: Page) => stage(page).locator('video')
const waves = () => {
  // Two seconds of synthetic PCM, long enough to stop and repeat the same question.
  const audio = Buffer.alloc(44 + 64000)
  audio.write('RIFF')
  audio.writeUInt32LE(audio.length - 8, 4)
  audio.write('WAVEfmt ', 8)
  audio.writeUInt32LE(16, 16)
  audio.writeUInt16LE(1, 20)
  audio.writeUInt16LE(1, 22)
  audio.writeUInt32LE(16000, 24)
  audio.writeUInt32LE(32000, 28)
  audio.writeUInt16LE(2, 32)
  audio.writeUInt16LE(16, 34)
  audio.write('data', 36)
  audio.writeUInt32LE(audio.length - 44, 40)
  for (let i = 0; i < 32000; i++) audio.writeInt16LE(Math.trunc(Math.sin(i * 0.14) * 1600), 44 + i * 2)
  return audio
}
async function prepare(page: Page) {
  const audio = waves()
  const utterances: { interviewer: string; text: string }[] = []
  await page.route('**/api/services', (r) => r.fulfill({ json: { llm: false, speech: true } }))
  await page.route('**/api/speech/speak', (r) => {
    utterances.push(r.request().postDataJSON())
    return r.fulfill({ body: audio, contentType: 'audio/wav' })
  })
  await register(page)
  await page.getByRole('link', { name: '进入面试准备' }).click()
  await page.getByLabel('主问题数量').selectOption('1')
  return utterances
}
test.afterEach(async ({ page }) => expect(await page.pageErrors()).toEqual([]))

test('可切换五位面试官，试播与正式面试的音色一致，刷新后保留，复述不重复合成', async ({ page }) => {
  const questions = await prepare(page)
  await button(page, '更换面试官').click()
  const people = page.getByRole('group', { name: '选择面试官' }).getByRole('button')
  await expect(people).toHaveCount(6)
  for (const [name, id] of [
    ['周', 'zhou'],
    ['陈', 'chen'],
    ['顾', 'gu'],
    ['许', 'xu'],
    ['程', 'cheng']
  ]) {
    const person = button(page, new RegExp('^' + name + '老师'))
    await person.click()
    await expect(person).toHaveAttribute('aria-pressed', 'true')
    await expect(page.locator('.preview-label span')).toHaveText(name + '老师')
    await button(page, '试播面试官声音').click()
    await button(page, '停止播放').click()
    expect(questions.at(-1)?.interviewer).toBe(id)
  }
  await button(page, '开始语音面试').click()
  await expect(stage(page)).toContainText('程老师')
  await expect(button(page, '停止播报')).toBeVisible()
  await button(page, '停止播报').click()
  await button(page, '关闭字幕').click()
  await expect(page.locator('.room-question')).toHaveCount(0)
  await button(page, '请求复述').click()
  await button(page, '停止播报').click()
  await button(page, '开启字幕').click()
  await expect(page.locator('.room-question')).toContainText('自我介绍')
  expect(questions).toHaveLength(6)
  expect(questions.at(-1)?.interviewer).toBe('cheng')
  await page.evaluate(() => localStorage.setItem('mockround.interviewer', 'xu'))
  await page.reload()
  await expect(stage(page)).toContainText('程老师')
  await expect.poll(() => questions.at(-1)?.interviewer).toBe('cheng')
  await expect(page.getByText(/实时评分|参考解析|给我提示|题库管理/)).toHaveCount(0)
  await button(page, '结束面试').click()
  await button(page, '继续面试').click()
  await expect(stage(page)).toBeVisible()
  await button(page, '结束面试').click()
  await button(page, '确认结束').click()
  await expect(page).toHaveURL(/\/reports\/\d+$/)
  await expect(page.getByText('已评要点得分率')).toBeVisible()
  expect(questions).toHaveLength(7)
})

test('本机视频不含声音。关闭、离开、面试结束时释放设备，字幕与小窗在小屏可共存', async ({ page }) => {
  await prepare(page)
  await button(page, '纯文字').click()
  await button(page, '开始文字面试').click()
  const video = preview(page)
  await expect(video).toBeHidden()
  await expect(stage(page)).toBeVisible()
  expect(await video.evaluate((node: HTMLVideoElement) => node.srcObject)).toBeNull()
  const open = async () => {
    await button(page, '开启摄像头').click()
    await expect(video).toBeVisible()
    return video.evaluateHandle((node: HTMLVideoElement) => {
      const stream = node.srcObject as MediaStream
      if (stream.getAudioTracks().length) throw new Error('预览不应请求麦克风')
      return stream.getVideoTracks()[0]
    })
  }
  const first = await open()
  for (const [width, height] of [
    [1366, 820],
    [820, 1080],
    [390, 844],
    [320, 630],
    [844, 390]
  ]) {
    await page.setViewportSize({ width, height })
    await checkWidth(page)
    const a = await page.locator('.subtitles').boundingBox()
    const b = await video.boundingBox()
    expect(a!.x + a!.width).toBeLessThan(b!.x)
    expect((await button(page, '结束面试').boundingBox())!.y).toBeLessThan(height)
  }
  await button(page, '关闭预览').click()
  await expect.poll(() => first.evaluate((track) => track.readyState)).toBe('ended')
  const disconnected = await open()
  await disconnected.evaluate((track) => track.dispatchEvent(new Event('ended')))
  await expect(page.getByRole('alert')).toContainText('摄像头已断开')
  await expect(video).toBeHidden()
  await expect.poll(() => disconnected.evaluate((track) => track.readyState)).toBe('ended')
  const second = await open()
  await button(page, '更多操作').click()
  await button(page, '暂时离开').click()
  await expect(page).toHaveURL(/\/reports$/)
  await expect.poll(() => second.evaluate((track) => track.readyState)).toBe('ended')
  await page.goBack()
  await expect(stage(page)).toBeVisible()
  await expect(video).toBeHidden()
  const third = await open()
  await button(page, '跳过本轮').click()
  await button(page, '跳过本轮').click()
  await expect(page).toHaveURL(/\/reports\/\d+$/)
  await expect.poll(() => third.evaluate((track) => track.readyState)).toBe('ended')
  await expect(page.getByText('已跳过 1')).toBeVisible()
})

test('取消摄像头授权后安全丢弃迟到的视频流，拒绝授权和无 WebGL 时也能继续', async ({ page }) => {
  await page.addInitScript(() => {
    Object.defineProperty(window, 'WebGL2RenderingContext', { value: undefined })
    const devices = navigator.mediaDevices
    const capture = devices.getUserMedia.bind(devices)
    let attempt = 0
    devices.getUserMedia = async (opts) => {
      if (!opts?.video || opts.audio !== false) throw new Error('只能申请视频预览')
      if (attempt++) throw new DOMException('denied', 'NotAllowedError')
      const stream = await capture(opts)
      const track = stream.getVideoTracks()[0]
      await new Promise<void>((resolve) =>
        window.addEventListener('allow-camera', () => resolve(), { once: true })
      )
      window.addEventListener('check-camera', () => {
        document.body.dataset.track = track.readyState
      })
      return stream
    }
  })
  await prepare(page)
  await button(page, '纯文字').click()
  await button(page, '开始文字面试').click()
  await expect(stage(page).locator('.meeting-host img')).toBeVisible()
  await button(page, '开启摄像头').click()
  await button(page, '取消开启摄像头').click()
  await expect
    .poll(() =>
      page.evaluate(() => {
        window.dispatchEvent(new Event('allow-camera'))
        window.dispatchEvent(new Event('check-camera'))
        return document.body.dataset.track
      })
    )
    .toBe('ended')
  await expect(preview(page)).toBeHidden()
  await button(page, '开启摄像头').click()
  await expect(page.getByRole('alert')).toContainText('未获得摄像头权限')
  await page.locator('#answer').fill('我想介绍我的课程项目')
  await button(page, '确认提交').click()
  await expect(page.locator('.call-progress')).toHaveText('主问题 1 / 1')
})

test('会议室语音转写核对后才提交。提前结束不会传送未确认的文字', async ({ page }) => {
  const utterances = await prepare(page)
  const answers: { action: string; text: string; inputMode: string }[] = []
  page.on('request', (r) => {
    if (r.url().endsWith('/answer')) answers.push(r.postDataJSON())
  })
  let uploads = 0
  await page.route('**/api/speech/transcribe', (r) => {
    uploads++
    const body = r.request().postDataBuffer()
    expect(body?.includes(Buffer.from('audio/wav'))).toBe(true)
    expect(body?.includes(Buffer.from('video/'))).toBe(false)
    return r.fulfill({ json: { text: '我喜欢计算机' } })
  })
  await button(page, '开始语音面试').click()
  await button(page, '开启摄像头').click()
  await expect(preview(page)).toBeVisible()
  await button(page, '开始回答').click()
  await expect(page.getByText(/正在录音 00:0[12]/)).toBeVisible()
  await expect(button(page, '请求复述')).toBeDisabled()
  await button(page, '结束回答').click()
  const draft = page.getByLabel(/核对转写/)
  await expect(draft).toHaveValue('我喜欢计算机')
  expect(uploads).toBe(1)
  expect(answers).toEqual([])
  await draft.fill('我喜欢计算机网络')
  await button(page, '确认提交').click()
  await expect(page.locator('.call-progress')).toHaveText('主问题 1 / 1')
  await expect.poll(() => utterances.length).toBe(2)
  await button(page, '文字作答').click()
  await page.locator('#answer').fill('这句话未确认，不应保存')
  await button(page, '结束面试').click()
  await button(page, '确认结束').click()
  await expect(page).toHaveURL(/\/reports\/\d+$/)
  expect(answers).toMatchObject([
    { action: 'ANSWER', text: '我喜欢计算机网络', inputMode: 'VOICE' },
    { action: 'END', text: '' }
  ])
  expect(uploads).toBe(1)
  expect(utterances).toHaveLength(2)
})
