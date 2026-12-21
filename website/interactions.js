// The demo never requests access to the microphone or the desktop.
(() => {
  const root = document.documentElement;
  const links = document.querySelectorAll('.hero-ctas a, .platforms .btn');
  const running = new Set();
  function animate(element, frames, options) {
    if (root.dataset.motion !== 'on' || !element.animate) return;
    const effect = element.animate(frames, options);
    running.add(effect);
    effect.onfinish = effect.oncancel = () => running.delete(effect);
  }
  for (const link of links) {
    link.addEventListener('click', () => {
      animate(link, {scale:[1,.96,1.025,1]}, {duration:350,easing:'ease-out'});
    });
  }
  if ('IntersectionObserver' in window) {
    const cards = document.querySelectorAll('.platforms article, .questions details');
    const reveal = new IntersectionObserver(entries => {
      let i = 0;
      for (const entry of entries) {
        if (!entry.isIntersecting) continue;
        reveal.unobserve(entry.target);
        animate(entry.target,{opacity:[.45,1],translate:['0 16px','0 0']},
          {duration:470,delay:i++ * 65,easing:'cubic-bezier(.2,.7,.2,1)',fill:'backwards'});
      }
    }, {threshold:.15});
    cards.forEach(card => reveal.observe(card));
  }
  document.addEventListener('skyglide:motionchange', () => {
    if (root.dataset.motion === 'off') for (const effect of running) effect.cancel();
  });
})();

// Isolated examples. This component has no bridge to Android, speech or external sites.
;(() => {
  const area = document.querySelector('#android')
  if (!area) return
  const examples = [...area.querySelectorAll('[data-sample]')]
  const controls = area.querySelector('.phone-controls')
  const result = area.querySelector('#phone-result')
  const replies = {
    math: ['7 + 6 = 13'],
    search: ['YouTube would show results for “rain sounds”.'],
    timer: ['Clock would start a 5-minute timer.'],
    private: ['Share this email with your search app?', 'Search approved in this demo.'],
    draft: ['Wi-Fi settings would open here.']
  }
  let current = examples[0]
  let effect
  function present(answer, review) {
    result.textContent = answer
    controls.hidden = !review
    effect?.cancel()
    if (document.documentElement.dataset.motion === 'on' && result.animate) {
      effect = result.animate([{opacity: .35, transform:'translateY(5px)'}, {opacity: 1, transform:'none'}],
                              {duration: 240, easing: 'cubic-bezier(.2,.7,.2,1)'})
    }
  }
  examples.forEach(button => button.addEventListener('click', () => {
    current = button
    examples.forEach(other => other.setAttribute('aria-pressed', String(other === button)))
    const draft = button.dataset.sample === 'draft'
    area.querySelector('#phone-goal').textContent = ({draft:'Help me change networks', search:'Search YouTube for rain sounds', private:'Search for me@example.com'})[button.dataset.sample] || button.textContent
    area.querySelector('.phone-demo small').textContent = draft ? 'ChatGPT · Sample reply' : 'Example · Interactive preview'
    const messages = replies[button.dataset.sample]
    present(messages[0], messages.length > 1)
  }))
  function finish(approved) {
    if (controls.hidden) return
    current.focus({preventScroll: true})
    present(approved ? replies[current.dataset.sample][1] : 'Cancelled. Nothing opened.', false)
  }
  area.querySelector('#phone-confirm').addEventListener('click', () => finish(true))
  area.querySelector('#phone-cancel').addEventListener('click', () => finish(false))
  document.addEventListener('skyglide:motionchange', () => effect?.cancel())
})()

;(() => {
  const items = {
    home: ['Glide Home with the model picker, microphone and Set up Glide button', 'Tap the mic to allow recording, or type a request. Choose Set up Glide to use the floating bar over other apps.'],
    bar: ['Floating Ask Glide bar with voice and text input', 'Tap the logo over an app. Type a request or tap the mic and say “Scroll down”. Say “Stop” to finish.'],
    options: ['Glide bar settings with Quick navigation and Draw', 'Tap the sliders to change how Glide navigates. Choose Draw to sketch on the screen, or Hide to put the logo away.'],
    review: ['Search containing an email address with Confirm and Cancel', 'Check what Glide would share before searching for an email address. Cancel keeps the address on your phone.'],
    tools: ['Phone tools with a timer, maps, calendar and practice list', 'Try a timer, a place or a date. Practice on Tide and Reef before granting any screen access.'],
    settings: ['Android settings with Quick navigation enabled', 'Quick navigation opens common apps directly. Turn it off to review those shortcuts first.']
  }
  const panels = {
    welcome: ['SkyGlide welcome with a listening example', 'The animated welcome shows how listening works. Your microphone stays off until you turn it on.'],
    access: ['Check your microphone', 'Choose Automatic or your headset. Say “Open Calculator”. The test shows what Windows heard without opening an app.'],
    sharing: ['Optional screen sharing for the active window', 'Choose whether to share names or preview a single image. Review the image and choose Share once to send it to ChatGPT.'],
    shortcut: ['Bring SkyGlide back with Ctrl + Shift + Space', 'Press Ctrl + Shift + Space to open the bar. Ctrl + Shift + D toggles the mic. Use the start shortcut again to stop.'],
    stop: ['Stop listening or cancel a task', 'Press Esc twice to stop and clear desktop labels. You can also tap the square while listening.'],
    ready: ['SkyGlide is ready', 'Open the bar and try “Draw a line from Start to Stop”. The labels disappear after 30 seconds.'],
    bar: ['Compact SkyGlide command bar with a microphone and settings gear', 'Try “In Calculator add 7+6”. Drag the SkyGlide logo to move the bar.'],
    listening: ['Compact listening bar with the SkyGlide logo, input level and Stop button', 'Watch the blue bars respond as you speak. Tap the square to stop listening. Review sensitive actions before approving.'],
    settings: ['Windows recording device picker and sample account', 'Record a three-second sample and try Check 10 phrases. You can also set your action speed. Realtime voice is optional and billed separately.'],
    account: ['ChatGPT sign-in panel', 'Connect your plan for ChatGPT replies or continue with local shortcuts. You can test your microphone either way.']
  }
  let pauseTour
  function gallery(selector, attribute, folder, summary, entries) {
    const capture = document.querySelector(selector)
    const img = capture.querySelector('img')
    const controls = [...document.querySelectorAll('[data-' + attribute + ']')]
    let active = 0, effect
    const play = document.getElementById(attribute + '-play')
    const title = play.textContent
    let next
    function stop() {
      clearTimeout(next)
      next = undefined
      play.textContent = title
      play.setAttribute('aria-pressed', 'false')
      if (pauseTour === stop) pauseTour = null
    }
    function advance() {
      next = setTimeout(() => {
        if (active === controls.length - 1) return stop()
        show(active + 1)
        advance()
      }, 5600)
    }
    play.hidden = false
    play.addEventListener('click', () => {
      if (next) return stop()
      pauseTour?.()
      pauseTour = stop
      if (active === controls.length - 1) show(0)
      play.textContent = title.replace('Play', 'Pause')
      play.setAttribute('aria-pressed', 'true')
      advance()
    })
    document.addEventListener('visibilitychange', () => { if (document.hidden) stop() })
    document.querySelector('#film video').addEventListener('play', stop)
    controls.forEach((button, index) => button.addEventListener('click', () => {
      pauseTour?.()
      show(index)
    }))
    function show(index) {
      if (active === index) return
      const button = controls[index]
      const direction = Math.sign(index - active)
      active = index
      controls.forEach(other => other.setAttribute('aria-pressed', String(other === button)))
      const key = button.dataset[attribute]
      capture.href = img.src = folder + '/' + key + '.png'
      img.alt = entries[key][0]
      document.getElementById(summary).textContent = entries[key][1]
      effect?.cancel()
      if (document.documentElement.dataset.motion === 'on' && img.animate) {
        effect = img.animate([
          {transform:'translateX('+ direction * 24 +'px) rotate('+ direction * 2 +'deg)',opacity:.55},
          {transform:'translateX(0) rotate(0)',opacity:1}
        ], {duration:360,easing:'cubic-bezier(.17,.8,.2,1)'})
      }
    }
    document.addEventListener('skyglide:motionchange', () => {
      stop()
      effect?.cancel()
    })

    // A short horizontal swipe changes screens. Vertical movement still scrolls the page.
    let touch
    capture.addEventListener('touchstart', event => {
      touch = event.touches.length === 1 ? event.touches[0] : null
    }, {passive:true})
    capture.addEventListener('touchcancel', () => { touch = null })
    capture.addEventListener('touchend', event => {
      if (!touch || event.touches.length) return
      const end = event.changedTouches[0]
      const dx = end.clientX - touch.clientX, dy = end.clientY - touch.clientY
      touch = null
      if (Math.abs(dx) < 42 || Math.abs(dx) <= 1.6 * Math.abs(dy)) return
      if (event.cancelable) event.preventDefault()
      controls[(active - Math.sign(dx) + controls.length) % controls.length].click()
    }, {passive:false})

  }
  gallery('.capture', 'screen', 'android', 'screen-summary', items)
  gallery('.panel-shot', 'panel', 'windows', 'pc-summary', panels)

  const video = document.querySelector('#film video')
  const chapters = [...document.querySelectorAll('.chapters button')]
  const update = () => {
    const current = chapters.filter(button => Number(button.dataset.time) <= video.currentTime + .02).pop()
    for (const button of chapters) button.setAttribute('aria-current', String(button === current))
  }
  // Some hosts ignore byte ranges. Only load a seekable copy if a jump needs it.
  const status = document.querySelector('#chapter-status')
  let copy, selection = 0
  chapters.forEach(button => button.addEventListener('click', async () => {
    const request = ++selection
    const time = Number(button.dataset.time)
    status.textContent = ''
    video.focus({preventScroll:true})
    video.scrollIntoView({block:'nearest',behavior:'instant'})
    const ranges = video.seekable
    if (time && location.protocol !== 'file:' && !video.src.startsWith('blob:') &&
        (!ranges.length || ranges.end(ranges.length - 1) < time)) {
      video.pause()
      status.textContent = 'Loading this chapter…'
      try {
        copy ??= fetch(video.querySelector('source').src, {cache:'no-store'}).then(response => {
          if (!response.ok) throw new Error('Video unavailable')
          return response.blob()
        }).then(blob => URL.createObjectURL(blob))
        const url = await copy
        if (request !== selection) return
        video.src = url
        status.textContent = ''
      } catch {
        copy = null
        if (request === selection) status.textContent = 'Unable to load that chapter. Try again or save the tour.'
        return
      }
    }
    video.currentTime = time
    video.play().catch(() => {
      if (request === selection) status.textContent = 'Press play to start this chapter.'
    })
  }))
  video.addEventListener('timeupdate', update)
  update()
})()

// This example has no device or account connection.
;(() => {
  const area = document.getElementById('assisted')
  const scene = area.querySelector('.task-scene')
  const modes = [...area.querySelectorAll('[data-task]')]
  const actions = area.querySelector('.task-review')
  const copy = {
    guide: 'Search is highlighted. Nothing was clicked.',
    review: 'Click Search in Notes and check the updated controls?',
    approve: 'Search opened. The example now shows an empty search field.',
    cancel: 'Cancelled. Nothing changed in Notes.'
  }
  function show(step) {
    scene.dataset.step = step
    actions.hidden = step !== 'review'
    const guide = step === 'guide'
    modes.forEach(button => button.setAttribute('aria-pressed', String(button.dataset.task === (guide ? 'guide' : 'assist'))))
    area.querySelector('#task-request').textContent = guide ? '“Guide me to Search”' : '“Assist me, click Search”'
    area.querySelector('#task-result').textContent = copy[step]
    area.querySelector('.task-field span').textContent = step === 'approve' ? 'Search notes…' : 'Search'
  }
  modes.forEach(button => button.addEventListener('click', () => show(button.dataset.task === 'guide' ? 'guide' : 'review')))
  for (const choice of ['cancel', 'approve']) {
    area.querySelector('#task-' + choice).addEventListener('click', () => {
      show(choice)
      modes[1].focus({preventScroll:true})
    })
  }
  area.addEventListener('keydown', e => {
    if (e.key === 'Escape' && !actions.hidden) area.querySelector('#task-cancel').click()
  })
})()
