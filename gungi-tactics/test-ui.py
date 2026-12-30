from pathlib import Path
import os
from playwright.sync_api import sync_playwright
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.getenv('CHROMIUM_EXECUTABLE') or None,args=['--no-sandbox','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader'])
    page=browser.new_page(viewport={'width':393,'height':852},device_scale_factor=1)
    errors=[];page.on('pageerror',lambda e:errors.append(str(e)));page.on('console',lambda msg:print('console',msg.type,msg.text[:250]) if msg.type in ('error','warning') else None)
    page.goto(Path('app/src/main/assets/index.html').resolve().as_uri())
    page.wait_for_timeout(400)
    page.screenshot(path='../fantasy-home.png')
    page.locator('[data-mode=local]').click()
    page.locator('#start').click()
    page.wait_for_timeout(1500)
    assert page.locator('#arena3d canvas').count()==1,errors
    assert page.locator('#arena3d').is_visible(),errors
    page.screenshot(path='../fantasy-3d.png')
    # Ray-picking: choose the white soldier at row 6 col 0; then move one square forward.
    pt=page.evaluate('Arena3D.screenPoint(54)')
    page.mouse.click(pt['x'],pt['y'])
    page.wait_for_timeout(300)
    assert page.locator('#hint').inner_text().startswith('الجندي')
    pt=page.evaluate('Arena3D.screenPoint(45)')
    page.mouse.click(pt['x'],pt['y'])
    assert page.locator('#moveCount').inner_text()=='1 حركة'
    page.locator('#undo').click()
    assert page.locator('#moveCount').inner_text()=='0 حركة'
    page.locator('#rotate3d').click()
    page.wait_for_timeout(400)
    page.screenshot(path='../fantasy-rotated.png')
    page.locator('[data-view="2d"]').click()
    assert page.locator('#flatBoard').is_visible()
    page.screenshot(path='../fantasy-2d.png')
    # Play actual move in 2D and ensure state persists in 3D.
    for c in page.locator('.cell').filter(has=page.locator('.token.w')).all():
        c.click()
        if page.locator('#board .cell.target').count():break
    assert page.locator('#board .cell.target').count()>0
    page.locator('#board .cell.target').first.click()
    assert page.locator('#moveCount').inner_text()=='1 حركة'
    page.locator('[data-view="3d"]').click()
    assert page.locator('#arena3d').is_visible()
    page.locator('#guideQuick').click()
    assert page.locator('#miniBoard .cell').count()==81
    assert page.locator('[data-piece]').count()==6
    page.locator('[data-piece=H]').click()
    assert page.locator('#miniBoard .cell.target').count()==8
    page.locator('[data-tier="3"]').click()
    assert page.locator('#miniBoard .cell.target').count()==12
    page.screenshot(path='../fantasy-guide.png')
    page.locator('[data-piece=R]').click()
    page.locator('[data-tier="3"]').click()
    assert page.locator('#miniBoard .cell.target').count()==16
    page.locator('[data-piece=B]').click()
    page.locator('[data-tier="2"]').click()
    assert page.locator('#miniBoard .cell.target').count()==12
    page.locator('[data-piece=C]').click()
    assert page.locator('[data-tier="3"]').is_disabled()
    assert not errors,errors
    browser.close()
    print('All UI checks passed (WebGL 3D, orientation, flat board, switching, moves, interactive tutorial).')
