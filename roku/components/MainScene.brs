' Telvo para Roku: estado do app, telas e navegação pelo controle.
' Mesmo fluxo do Telvo Tizen (app.js), adaptado ao SceneGraph.

sub init()
    m.top.backgroundColor = "0x0A0B10FF"
    m.top.backgroundUri = ""
    for each id in ["video", "home", "cards", "status", "clock", "live", "panel", "groupList", "chList", "banner", "bannerTop", "bannerName", "vod", "vodTitle", "catList", "grid", "vodMsg", "series", "sCover", "sName", "sPlot", "seasonList", "epList", "sMsg", "toast", "toastText", "toastTimer", "bannerTimer", "clockTimer"]
        m[id] = m.top.FindNode(id)
    end for

    m.playlist = regRead("playlist", invalid)
    if m.playlist = invalid then m.playlist = TelvoPreset()
    m.favSet = {}
    m.favSet.SetModeCaseSensitive()
    for each u in regRead("favs", [])
        m.favSet[u] = true
    end for
    m.favNode = CreateObject("roSGNode", "ContentNode")
    m.favNode.title = "★ Favoritos"
    m.recents = regRead("recents", [])
    m.cat = {}
    m.tasks = {}
    m.liveRoot = invalid
    m.liveState = ""
    m.curGroup = invalid
    m.curIdx = 0
    m.playing = ""
    m.homeIdx = 0

    m.groupList.ObserveField("itemFocused", "onGroupFocused")
    m.groupList.ObserveField("itemSelected", "onGroupSelected")
    m.chList.ObserveField("itemSelected", "onChannelSelected")
    m.catList.ObserveField("itemFocused", "onCatFocused")
    m.catList.ObserveField("itemSelected", "onCatSelected")
    m.grid.ObserveField("itemSelected", "onGridSelected")
    m.seasonList.ObserveField("itemFocused", "onSeasonFocused")
    m.seasonList.ObserveField("itemSelected", "onSeasonSelected")
    m.epList.ObserveField("itemSelected", "onEpisodeSelected")
    m.video.ObserveField("state", "onVideoState")
    m.video.ObserveField("position", "onVideoPosition")
    m.toastTimer.ObserveField("fire", "onToastTimer")
    m.bannerTimer.ObserveField("fire", "onBannerTimer")
    m.clockTimer.ObserveField("fire", "updateClock")
    m.clockTimer.control = "start"

    updateClock()
    showHome()
    if m.playlist = invalid or toStr(m.playlist.url) = ""
        askLogin()
    else
        loadLive()
    end if
end sub

' ---------- Utilidades de tela ----------

sub setScreen(name as string)
    m.screen = name
    m.home.visible = (name = "home")
    m.live.visible = (name = "live")
    m.vod.visible = (name = "vod")
    m.series.visible = (name = "series")
end sub

sub toast(text as string)
    m.toastText.text = text
    m.toast.visible = true
    m.toastTimer.control = "stop"
    m.toastTimer.control = "start"
end sub

sub onToastTimer()
    m.toast.visible = false
end sub

sub updateClock()
    dt = CreateObject("roDateTime")
    dt.ToLocalTime()
    m.clock.text = dt.GetHours().ToStr() + ":" + Right("0" + dt.GetMinutes().ToStr(), 2)
end sub

sub callApi(req as object, callback as string)
    req.url = toStr(m.playlist.url)
    t = CreateObject("roSGNode", "Api")
    t.req = req
    t.ObserveField("status", callback)
    m.tasks[req.action] = t
    t.control = "RUN"
end sub

' ---------- Início ----------

sub showHome()
    setScreen("home")
    m.video.visible = false
    buildCards()
    m.top.SetFocus(true)
end sub

sub buildCards()
    m.cardDefs = [
        { key: "live", title: "TV ao vivo" },
        { key: "movies", title: "Filmes" },
        { key: "series", title: "Séries" }
    ]
    if m.recents.Count() > 0 then m.cardDefs.Push({ key: "continue", title: "Continuar" })
    if m.homeIdx >= m.cardDefs.Count() then m.homeIdx = 0
    m.cards.RemoveChildrenIndex(m.cards.GetChildCount(), 0)
    m.cardBgs = []
    for i = 0 to m.cardDefs.Count() - 1
        d = m.cardDefs[i]
        g = m.cards.CreateChild("Group")
        g.translation = [i * 432, 0]
        bg = g.CreateChild("Poster")
        bg.uri = "pkg:/images/fill.9.png"
        bg.width = 400
        bg.height = 240
        m.cardBgs.Push(bg)
        t = g.CreateChild("Label")
        t.translation = [32, 96]
        t.width = 336
        t.text = d.title
        t.color = "0xFFFFFFFF"
        t.font = makeFont("font:BoldSystemFontFile", 44)
        s = g.CreateChild("Label")
        s.translation = [32, 160]
        s.width = 336
        s.text = cardSub(d.key)
        s.color = "0xD8DCE8B0"
        s.font = makeFont("font:SystemFontFile", 26)
    end for
    drawCards()
    drawStatus()
end sub

function makeFont(uri as string, size as integer) as object
    f = CreateObject("roSGNode", "Font")
    f.uri = uri
    f.size = size
    return f
end function

function cardSub(key as string) as string
    if key = "live"
        if m.liveRoot <> invalid then return countChannels().ToStr() + " canais"
        if m.liveState = "loading" then return "Carregando…"
        return "Canais da sua lista"
    else if key = "movies"
        return "Catálogo completo"
    else if key = "series"
        return "Temporadas e episódios"
    else if key = "continue"
        return toStr(m.recents[0].title)
    end if
    return ""
end function

sub drawCards()
    for i = 0 to m.cardBgs.Count() - 1
        if i = m.homeIdx
            m.cardBgs[i].blendColor = "0x3D5AFEFF"
        else
            m.cardBgs[i].blendColor = "0x1E2330FF"
        end if
    end for
end sub

sub drawStatus()
    name = toStr(m.playlist.name)
    if m.liveState = "loading"
        m.status.text = "Carregando canais de " + name + "…"
    else if m.liveState = "error"
        m.status.text = m.liveError
    else if m.liveRoot <> invalid
        m.status.text = name + " · " + countChannels().ToStr() + " canais"
    else
        m.status.text = ""
    end if
end sub

function countChannels() as integer
    if m.liveRoot = invalid then return 0
    n = 0
    for i = 0 to m.liveRoot.GetChildCount() - 1
        g = m.liveRoot.GetChild(i)
        if not g.IsSameNode(m.favNode) then n = n + g.GetChildCount()
    end for
    return n
end function

function homeKey(key as string) as boolean
    if key = "left"
        if m.homeIdx > 0 then m.homeIdx = m.homeIdx - 1
        drawCards()
    else if key = "right"
        if m.homeIdx < m.cardDefs.Count() - 1 then m.homeIdx = m.homeIdx + 1
        drawCards()
    else if key = "OK"
        openCard(m.cardDefs[m.homeIdx].key)
    else if key = "options"
        listMenu()
    else if key = "back"
        m.top.exitApp = true
    else
        return false
    end if
    return true
end function

sub openCard(key as string)
    if key = "live"
        if m.liveRoot <> invalid
            showLive()
        else if m.liveState = "loading"
            toast("Os canais ainda estão carregando")
        else
            loadLive()
        end if
    else if key = "movies" or key = "series"
        showVod(key)
    else if key = "continue"
        r = m.recents[0]
        playVod([r], 0)
    end if
end sub

' ---------- Lista (conta Xtream) ----------

sub loadLive()
    m.liveState = "loading"
    m.liveRoot = invalid
    m.cat = {}
    if m.screen = "home" then buildCards()
    callApi({ action: "live" }, "onLive")
end sub

sub onLive(ev as object)
    t = ev.GetRoSGNode()
    if t.status = "ok"
        m.liveRoot = t.result
        m.liveState = ""
        buildFavs()
        if m.savePending = true
            regWrite("playlist", m.playlist)
            m.savePending = false
            toast("Lista salva")
        end if
    else
        m.liveState = "error"
        m.liveError = "Não deu para carregar: " + t.error
        toast(m.liveError)
        if m.savePending = true
            m.savePending = false
            m.playlist = m.prevPlaylist
            if m.playlist = invalid then m.playlist = { name: "", url: "" }
        end if
    end if
    if m.screen = "home" then buildCards()
end sub

sub listMenu()
    showDialog("Lista", ["Lista atual: " + toStr(m.playlist.name)], ["Atualizar canais e filmes", "Entrar com outra conta", "Voltar"], "onListMenu")
end sub

sub onListMenu()
    i = m.top.dialog.buttonSelected
    closeDialog()
    if i = 0
        loadLive()
        toast("Atualizando…")
    else if i = 1
        askLogin()
    end if
end sub

' Pede servidor, usuário e senha (Xtream), um de cada vez.
sub askLogin()
    m.login = {}
    askText("Servidor", "Endereço do servidor (ex.: http://exemplo.com:8080)", "http://", "onLoginServer")
end sub

sub onLoginServer()
    d = m.top.dialog
    if d.buttonSelected <> 0
        closeDialog()
        return
    end if
    m.login.server = d.text.Trim()
    closeDialog()
    askText("Usuário", "Usuário da conta", "", "onLoginUser")
end sub

sub onLoginUser()
    d = m.top.dialog
    if d.buttonSelected <> 0
        closeDialog()
        return
    end if
    m.login.user = d.text.Trim()
    closeDialog()
    askText("Senha", "Senha da conta", "", "onLoginPass")
end sub

sub onLoginPass()
    d = m.top.dialog
    if d.buttonSelected <> 0
        closeDialog()
        return
    end if
    pass = d.text.Trim()
    closeDialog()
    server = m.login.server
    while Right(server, 1) = "/"
        server = Left(server, Len(server) - 1)
    end while
    if LCase(Left(server, 4)) <> "http" then server = "http://" + server
    host = server.Replace("http://", "").Replace("https://", "")
    m.prevPlaylist = m.playlist
    m.playlist = { name: host, url: server + "/get.php?username=" + urlEnc(m.login.user) + "&password=" + urlEnc(pass) + "&type=m3u_plus&output=m3u8" }
    m.savePending = true
    loadLive()
end sub

' ---------- Diálogos ----------

sub showDialog(title as string, message as object, buttons as object, callback as string)
    d = CreateObject("roSGNode", "StandardMessageDialog")
    if d = invalid
        d = CreateObject("roSGNode", "Dialog")
        d.message = message.Join(Chr(10))
    else
        d.message = message
    end if
    d.title = title
    d.buttons = buttons
    d.ObserveField("buttonSelected", callback)
    m.top.dialog = d
end sub

sub askText(title as string, message as string, value as string, callback as string)
    d = CreateObject("roSGNode", "StandardKeyboardDialog")
    if d = invalid
        d = CreateObject("roSGNode", "KeyboardDialog")
        d.message = message
    else
        d.message = [message]
    end if
    d.title = title
    d.text = value
    d.buttons = ["Continuar", "Cancelar"]
    d.ObserveField("buttonSelected", callback)
    m.top.dialog = d
end sub

sub closeDialog()
    if m.top.dialog <> invalid then m.top.dialog.close = true
end sub

' ---------- TV ao vivo ----------

sub buildFavs()
    m.favNode.RemoveChildrenIndex(m.favNode.GetChildCount(), 0)
    if m.favSet.Count() > 0
        for i = 0 to m.liveRoot.GetChildCount() - 1
            g = m.liveRoot.GetChild(i)
            for j = 0 to g.GetChildCount() - 1
                ch = g.GetChild(j)
                if m.favSet.DoesExist(ch.url) then m.favNode.AppendChild(ch.Clone(false))
            end for
        end for
    end if
    if m.favNode.GetChildCount() > 0 then m.liveRoot.InsertChild(m.favNode, 0)
end sub

sub showLive()
    setScreen("live")
    m.video.visible = true
    m.groupList.content = m.liveRoot
    last = regRead("lastChannel", invalid)
    if m.playing = "live" and m.curGroup <> invalid
        showPanel(true)
        return
    end if
    if last <> invalid
        for i = 0 to m.liveRoot.GetChildCount() - 1
            g = m.liveRoot.GetChild(i)
            if g.title = toStr(last.group) and last.index < g.GetChildCount()
                m.groupList.jumpToItem = i
                playChannel(g, last.index)
                return
            end if
        end for
    end if
    showPanel(false)
end sub

sub showPanel(onChannels as boolean)
    m.panel.visible = true
    m.banner.visible = false
    if onChannels and m.curGroup <> invalid
        idx = groupIndexOf(m.curGroup)
        if idx >= 0 and m.groupList.itemFocused <> idx then m.groupList.jumpToItem = idx
        m.chList.content = m.curGroup
        m.chList.jumpToItem = m.curIdx
        m.chList.SetFocus(true)
    else
        m.groupList.SetFocus(true)
    end if
end sub

function groupIndexOf(g as object) as integer
    for i = 0 to m.liveRoot.GetChildCount() - 1
        if m.liveRoot.GetChild(i).IsSameNode(g) then return i
    end for
    return -1
end function

sub hidePanel()
    m.panel.visible = false
    m.top.SetFocus(true)
end sub

sub onGroupFocused()
    g = m.liveRoot.GetChild(m.groupList.itemFocused)
    if g <> invalid then m.chList.content = g
end sub

sub onGroupSelected()
    m.chList.SetFocus(true)
end sub

sub onChannelSelected()
    playChannel(m.chList.content, m.chList.itemSelected)
end sub

sub playChannel(g as object, i as integer)
    ch = g.GetChild(i)
    if ch = invalid then return
    m.curGroup = g
    m.curIdx = i
    c = CreateObject("roSGNode", "ContentNode")
    c.url = ch.url
    c.title = ch.title
    c.streamFormat = ch.streamFormat
    c.live = true
    m.playing = "live"
    m.video.enableUI = false
    m.video.content = c
    m.video.control = "play"
    regWrite("lastChannel", { group: g.title, index: i })
    hidePanel()
    showBanner()
end sub

sub zap(d as integer)
    if m.curGroup = invalid then return
    n = m.curGroup.GetChildCount()
    if n = 0 then return
    playChannel(m.curGroup, (m.curIdx + d + n) mod n)
end sub

sub showBanner()
    ch = m.curGroup.GetChild(m.curIdx)
    if ch = invalid then return
    star = ""
    if m.favSet.DoesExist(ch.url) then star = "★  "
    m.bannerTop.text = (m.curIdx + 1).ToStr() + "  ·  " + m.curGroup.title
    m.bannerName.text = star + ch.title
    m.banner.visible = true
    m.bannerTimer.control = "stop"
    m.bannerTimer.control = "start"
end sub

sub onBannerTimer()
    m.banner.visible = false
end sub

sub toggleFav(ch as object)
    if ch = invalid then return
    url = ch.url
    hadFavGroup = m.favNode.GetChildCount() > 0
    if m.favSet.DoesExist(url)
        m.favSet.Delete(url)
        for i = m.favNode.GetChildCount() - 1 to 0 step -1
            if m.favNode.GetChild(i).url = url then m.favNode.RemoveChildIndex(i)
        end for
        toast(ch.title + " saiu dos favoritos")
    else
        m.favSet[url] = true
        m.favNode.AppendChild(ch.Clone(false))
        toast("★ " + ch.title + " nos favoritos")
    end if
    regWrite("favs", m.favSet.Keys())
    ' O grupo ★ Favoritos aparece ou some no topo: mantém o foco no mesmo grupo.
    hasFavGroup = m.favNode.GetChildCount() > 0
    if hasFavGroup and not hadFavGroup
        m.liveRoot.InsertChild(m.favNode, 0)
        m.groupList.jumpToItem = m.groupList.itemFocused + 1
    else if hadFavGroup and not hasFavGroup
        m.liveRoot.RemoveChild(m.favNode)
        if m.curGroup <> invalid and m.curGroup.IsSameNode(m.favNode) then m.curGroup = invalid
        m.groupList.jumpToItem = 0
    end if
end sub

sub leaveLive()
    m.video.control = "stop"
    m.playing = ""
    m.curGroup = invalid
    m.banner.visible = false
    showHome()
end sub

function liveKey(key as string) as boolean
    if m.panel.visible
        if key = "right" and m.groupList.HasFocus()
            m.chList.SetFocus(true)
        else if key = "left" and m.chList.HasFocus()
            m.groupList.SetFocus(true)
        else if key = "options" and m.chList.HasFocus()
            toggleFav(m.chList.content.GetChild(m.chList.itemFocused))
        else if key = "back"
            if m.chList.HasFocus()
                m.groupList.SetFocus(true)
            else if m.playing = "live" and m.curGroup <> invalid
                hidePanel()
            else
                leaveLive()
            end if
        else
            return false
        end if
        return true
    end if
    if key = "up" or key = "channelup"
        zap(-1)
    else if key = "down" or key = "channeldown"
        zap(1)
    else if key = "OK" or key = "left" or key = "back"
        showPanel(true)
    else if key = "right"
        showBanner()
    else if key = "options"
        if m.curGroup <> invalid then toggleFav(m.curGroup.GetChild(m.curIdx))
        showBanner()
    else if key = "play"
        if m.video.state = "playing"
            m.video.control = "pause"
        else
            m.video.control = "resume"
        end if
    else
        return false
    end if
    return true
end function

' ---------- Filmes e séries ----------

sub showVod(kind as string)
    m.vodKind = kind
    setScreen("vod")
    if kind = "movies"
        m.vodTitle.text = "Filmes"
    else
        m.vodTitle.text = "Séries"
    end if
    root = m.cat[kind]
    if root = invalid
        m.catList.content = invalid
        m.grid.content = invalid
        m.vodMsg.text = "Carregando catálogo…"
        m.top.SetFocus(true)
        if m.tasks[kind] = invalid or m.tasks[kind].status <> "" then callApi({ action: kind }, "onVod")
    else
        setVodContent(root)
    end if
end sub

sub onVod(ev as object)
    t = ev.GetRoSGNode()
    kind = t.req.action
    m.tasks.Delete(kind)
    if t.status = "ok"
        m.cat[kind] = t.result
        if m.screen = "vod" and m.vodKind = kind then setVodContent(t.result)
    else if m.screen = "vod" and m.vodKind = kind
        m.vodMsg.text = "Não deu para carregar: " + t.error
    end if
end sub

sub setVodContent(root as object)
    if root.GetChildCount() = 0
        m.vodMsg.text = "Nada por aqui nesta lista."
        m.top.SetFocus(true)
        return
    end if
    m.vodMsg.text = ""
    if m.catList.content = invalid or not m.catList.content.IsSameNode(root)
        m.catList.content = root
        m.grid.content = root.GetChild(0)
    end if
    m.catList.SetFocus(true)
end sub

sub onCatFocused()
    root = m.catList.content
    if root <> invalid then m.grid.content = root.GetChild(m.catList.itemFocused)
end sub

sub onCatSelected()
    if m.grid.content <> invalid and m.grid.content.GetChildCount() > 0 then m.grid.SetFocus(true)
end sub

sub onGridSelected()
    it = m.grid.content.GetChild(m.grid.itemSelected)
    if it = invalid then return
    if m.vodKind = "movies"
        playVod([{ title: it.title, sub: "", url: it.url, fmt: it.streamFormat, poster: it.HDPosterUrl }], 0)
    else
        openSeries(it)
    end if
end sub

function vodKey(key as string) as boolean
    if key = "right" and m.catList.HasFocus()
        onCatSelected()
    else if key = "left" and m.grid.HasFocus()
        m.catList.SetFocus(true)
    else if key = "back"
        if m.grid.HasFocus()
            m.catList.SetFocus(true)
        else
            showHome()
        end if
    else
        return false
    end if
    return true
end function

sub openSeries(it as object)
    m.seriesItem = it
    setScreen("series")
    m.sCover.uri = it.HDPosterUrl
    m.sName.text = it.title
    m.sPlot.text = it.description
    m.seasonList.content = invalid
    m.epList.content = invalid
    m.seasonRoot = invalid
    m.sMsg.text = "Carregando episódios…"
    m.top.SetFocus(true)
    callApi({ action: "seriesInfo", id: it.id }, "onSeriesInfo")
end sub

sub onSeriesInfo(ev as object)
    t = ev.GetRoSGNode()
    if m.screen <> "series" or t.req.id <> m.seriesItem.id then return
    if t.status <> "ok"
        m.sMsg.text = "Não deu para carregar: " + t.error
        return
    end if
    m.sMsg.text = ""
    m.seasonRoot = t.result
    if m.sPlot.text = "" then m.sPlot.text = t.result.description
    m.seasonList.content = m.seasonRoot
    m.epList.content = m.seasonRoot.GetChild(0)
    m.epList.SetFocus(true)
end sub

sub onSeasonFocused()
    if m.seasonRoot <> invalid then m.epList.content = m.seasonRoot.GetChild(m.seasonList.itemFocused)
end sub

sub onSeasonSelected()
    m.epList.SetFocus(true)
end sub

sub onEpisodeSelected()
    season = m.epList.content
    queue = []
    for i = 0 to season.GetChildCount() - 1
        e = season.GetChild(i)
        queue.Push({ title: m.seriesItem.title, sub: season.title + " · " + e.title, url: e.url, fmt: e.streamFormat, poster: m.seriesItem.HDPosterUrl })
    end for
    playVod(queue, m.epList.itemSelected)
end sub

function seriesKey(key as string) as boolean
    if key = "right" and m.seasonList.HasFocus()
        m.epList.SetFocus(true)
    else if key = "left" and m.epList.HasFocus()
        m.seasonList.SetFocus(true)
    else if key = "back"
        setScreen("vod")
        m.grid.SetFocus(true)
    else
        return false
    end if
    return true
end function

' ---------- Player de filmes e episódios ----------

function progressOf(url as string) as dynamic
    for each r in m.recents
        if r.url = url then return r
    end for
    return invalid
end function

' Pergunta se continua de onde parou, como no Tizen.
sub playVod(queue as object, index as integer)
    m.queue = queue
    m.qIdx = index
    m.backTo = m.screen
    p = progressOf(queue[index].url)
    if p = invalid
        startVod(0)
        return
    end if
    m.resumeAt = p.pos
    showDialog(queue[index].title, ["Você parou em " + clockText(p.pos) + " de " + clockText(p.dur) + "."], ["Continuar", "Começar do início"], "onResumeDialog")
end sub

sub onResumeDialog()
    i = m.top.dialog.buttonSelected
    closeDialog()
    if i = 0
        startVod(m.resumeAt)
    else
        startVod(0)
    end if
end sub

sub startVod(startAt as integer)
    item = m.queue[m.qIdx]
    c = CreateObject("roSGNode", "ContentNode")
    c.url = item.url
    c.title = item.title
    c.description = toStr(item.sub)
    c.streamFormat = toStr(item.fmt)
    c.HDPosterUrl = toStr(item.poster)
    if startAt > 0 then c.PlayStart = startAt
    m.playing = "vod"
    m.lastSave = 0
    setScreen("player")
    m.video.enableUI = true
    m.video.visible = true
    m.video.content = c
    m.video.control = "play"
    m.video.SetFocus(true)
end sub

sub saveProgress()
    if m.playing <> "vod" then return
    item = m.queue[m.qIdx]
    secs = Int(m.video.position)
    dur = Int(m.video.duration)
    if dur <= 0 then return
    list = []
    if secs > 30 and secs < dur * 0.95
        list.Push({ title: item.title, sub: toStr(item.sub), url: item.url, fmt: toStr(item.fmt), poster: toStr(item.poster), pos: secs, dur: dur })
    end if
    for each r in m.recents
        if r.url <> item.url and list.Count() < 12 then list.Push(r)
    end for
    m.recents = list
    regWrite("recents", list)
end sub

sub onVideoPosition()
    if m.playing = "vod" and m.video.position - m.lastSave >= 15
        m.lastSave = m.video.position
        saveProgress()
    end if
end sub

sub onVideoState()
    s = m.video.state
    if s = "error"
        if m.playing = "live"
            toast("Canal fora do ar ou sem sinal")
        else if m.playing = "vod"
            toast("Não foi possível reproduzir")
            leaveVod()
        end if
    else if s = "finished" and m.playing = "vod"
        saveProgress()
        if m.qIdx + 1 < m.queue.Count()
            m.qIdx = m.qIdx + 1
            startVod(0)
        else
            leaveVod()
        end if
    end if
end sub

sub leaveVod()
    saveProgress()
    m.playing = ""
    m.video.control = "stop"
    m.video.visible = false
    if m.backTo = "vod"
        setScreen("vod")
        m.grid.SetFocus(true)
    else if m.backTo = "series"
        setScreen("series")
        m.epList.SetFocus(true)
    else
        showHome()
    end if
end sub

' ---------- Controle remoto ----------

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if m.screen = "home" then return homeKey(key)
    if m.screen = "live" then return liveKey(key)
    if m.screen = "vod" then return vodKey(key)
    if m.screen = "series" then return seriesKey(key)
    if m.screen = "player" and key = "back"
        leaveVod()
        return true
    end if
    return false
end function
