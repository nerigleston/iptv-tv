' Tarefa de rede: Xtream (player_api.php) ou lista M3U comum.
' Porta de data.js do Telvo Tizen. Devolve árvores de ContentNode
' (passam entre threads por referência, sem copiar milhares de itens).

sub init()
    m.top.functionName = "fetchData"
end sub

sub fetchData()
    req = m.top.req
    m.err = ""
    res = invalid
    acc = xtreamAccount(toStr(req.url))
    action = req.action
    if action = "live"
        if acc <> invalid
            res = liveXtream(acc)
        else
            res = liveM3u(toStr(req.url))
        end if
    else if acc = invalid
        m.err = "esta lista não tem filmes e séries"
    else if action = "movies"
        res = vodXtream(acc, "get_vod_categories", "get_vod_streams", false)
    else if action = "series"
        res = vodXtream(acc, "get_series_categories", "get_series", true)
    else if action = "seriesInfo"
        res = seriesInfo(acc, toStr(req.id))
    end if
    if res = invalid
        if m.err = "" then m.err = "resposta inválida do servidor"
        m.top.error = m.err
        m.top.status = "erro"
    else
        m.top.result = res
        m.top.status = "ok"
    end if
end sub

' ---------- HTTP ----------

' Servidor IPTV às vezes derruba a conexão sem responder; tenta 3 vezes.
function httpGet(url as string) as dynamic
    for attempt = 1 to 3
        port = CreateObject("roMessagePort")
        ut = CreateObject("roUrlTransfer")
        ut.SetMessagePort(port)
        ut.SetUrl(url)
        ut.SetCertificatesFile("common:/certs/ca-bundle.crt")
        ut.InitClientCertificates()
        ut.EnableEncodings(true)
        ut.AddHeader("User-Agent", "Telvo/1.0 (Roku)")
        if ut.AsyncGetToString()
            msg = Wait(60000, port)
            if Type(msg) = "roUrlEvent"
                code = msg.GetResponseCode()
                if code >= 200 and code < 300 then return msg.GetString()
                if code > 0
                    m.err = "o servidor respondeu HTTP " + code.ToStr()
                else
                    m.err = "sem conexão com o servidor"
                end if
            else
                ut.AsyncCancel()
                m.err = "o servidor demorou demais"
            end if
        end if
        if attempt < 3 then Sleep(1000)
    end for
    return invalid
end function

function getJson(url as string) as dynamic
    text = httpGet(url)
    if text = invalid then return invalid
    j = ParseJson(text)
    if j = invalid then m.err = "resposta inválida do servidor"
    return j
end function

' ---------- Xtream ----------

function xtreamAccount(url as string) as dynamic
    re = CreateObject("roRegex", "^(https?://[^/?#]+)(/[^?#]*)?\?(.*)$", "i")
    mt = re.Match(url.Trim())
    if mt.Count() < 4 then return invalid
    if not CreateObject("roRegex", "(get|player_api)\.php$", "i").IsMatch(mt[2]) then return invalid
    ut = CreateObject("roUrlTransfer")
    user = invalid
    pass = invalid
    for each p in mt[3].Split("&")
        i = Instr(1, p, "=")
        if i > 1
            k = LCase(Left(p, i - 1))
            v = ut.Unescape(Mid(p, i + 1).Replace("+", " "))
            if k = "username" then user = v
            if k = "password" then pass = v
        end if
    end for
    if user = invalid or pass = invalid then return invalid
    u = ut.Escape(user)
    pw = ut.Escape(pass)
    return { base: mt[1], user: u, pass: pw, api: mt[1] + "/player_api.php?username=" + u + "&password=" + pw }
end function

' Cria um grupo por categoria, na ordem do servidor.
function categoryNodes(root as object, cats as dynamic) as object
    groups = {}
    if Type(cats) <> "roArray" then return groups
    for each c in cats
        if Type(c) = "roAssociativeArray"
            id = toStr(c.category_id)
            if id <> "" and not groups.DoesExist(id)
                g = root.CreateChild("ContentNode")
                g.title = toStr(c.category_name).Trim()
                groups[id] = g
            end if
        end if
    end for
    return groups
end function

function groupFor(root as object, groups as object, id as string) as object
    g = groups[id]
    if g = invalid
        g = groups["__sem_grupo"]
        if g = invalid
            g = root.CreateChild("ContentNode")
            g.title = "Sem grupo"
            groups["__sem_grupo"] = g
        end if
    end if
    return g
end function

sub removeEmpty(root as object)
    for i = root.GetChildCount() - 1 to 0 step -1
        if root.GetChild(i).GetChildCount() = 0 then root.RemoveChildIndex(i)
    end for
end sub

function liveXtream(acc as object) as dynamic
    cats = getJson(acc.api + "&action=get_live_categories")
    streams = getJson(acc.api + "&action=get_live_streams")
    if Type(streams) <> "roArray" then return invalid
    root = CreateObject("roSGNode", "ContentNode")
    groups = categoryNodes(root, cats)
    for each s in streams
        if Type(s) = "roAssociativeArray"
            id = toStr(s.stream_id)
            if id <> ""
                ch = groupFor(root, groups, toStr(s.category_id)).CreateChild("ContentNode")
                ch.title = toStr(s.name).Trim()
                ch.url = acc.base + "/live/" + acc.user + "/" + acc.pass + "/" + id + ".m3u8"
                ch.streamFormat = "hls"
                ch.HDPosterUrl = toStr(s.stream_icon)
                ch.live = true
            end if
        end if
    end for
    removeEmpty(root)
    if root.GetChildCount() = 0
        m.err = "a lista não tem nenhum canal"
        return invalid
    end if
    return root
end function

function rating(v as dynamic) as string
    r = Val(toStr(v))
    if r <= 0 then return ""
    r10 = Int(r * 10 + 0.5)
    if r10 mod 10 = 0 then return "★ " + Int(r10 / 10).ToStr()
    return "★ " + Int(r10 / 10).ToStr() + "," + (r10 mod 10).ToStr()
end function

function vodXtream(acc as object, catAction as string, listAction as string, isSeries as boolean) as dynamic
    cats = getJson(acc.api + "&action=" + catAction)
    items = getJson(acc.api + "&action=" + listAction)
    if Type(items) <> "roArray" then return invalid
    root = CreateObject("roSGNode", "ContentNode")
    groups = categoryNodes(root, cats)
    for each o in items
        if Type(o) = "roAssociativeArray"
            if isSeries
                id = toStr(o.series_id)
                poster = toStr(o.cover)
            else
                id = toStr(o.stream_id)
                poster = toStr(o.stream_icon)
            end if
            if id <> ""
                it = groupFor(root, groups, toStr(o.category_id)).CreateChild("ContentNode")
                it.id = id
                it.title = toStr(o.name).Trim()
                it.HDPosterUrl = poster
                it.HDGRIDPOSTERURL = poster
                it.SHORTDESCRIPTIONLINE1 = it.title
                it.SHORTDESCRIPTIONLINE2 = rating(o.rating)
                if isSeries
                    it.description = toStr(o.plot)
                else
                    ext = toStr(o.container_extension)
                    if ext = "" then ext = "mp4"
                    it.url = acc.base + "/movie/" + acc.user + "/" + acc.pass + "/" + id + "." + ext
                    it.streamFormat = streamFormatOf(ext)
                end if
            end if
        end if
    end for
    removeEmpty(root)
    return root
end function

function seriesInfo(acc as object, id as string) as dynamic
    r = getJson(acc.api + "&action=get_series_info&series_id=" + id)
    if Type(r) <> "roAssociativeArray" then return invalid
    lists = []
    eps = r.episodes
    if Type(eps) = "roArray"
        lists = eps
    else if Type(eps) = "roAssociativeArray"
        for each k in eps
            lists.Push(eps[k])
        end for
    end if
    bySeason = {}
    seasons = []
    for each arr in lists
        if Type(arr) = "roArray"
            i = 0
            for each e in arr
                i = i + 1
                if Type(e) = "roAssociativeArray" and toStr(e.id) <> ""
                    s = Int(Val(toStr(e.season)))
                    n = Int(Val(toStr(e.episode_num)))
                    if n = 0 then n = i
                    key = s.ToStr()
                    if not bySeason.DoesExist(key)
                        bySeason[key] = []
                        seasons.Push(s)
                    end if
                    info = e.info
                    if Type(info) <> "roAssociativeArray" then info = {}
                    ext = toStr(e.container_extension)
                    if ext = "" then ext = "mp4"
                    title = toStr(e.title)
                    if title = "" then title = "Episódio " + n.ToStr()
                    bySeason[key].Push({ n: n, title: title, plot: toStr(info.plot), ext: ext, url: acc.base + "/series/" + acc.user + "/" + acc.pass + "/" + toStr(e.id) + "." + ext })
                end if
            end for
        end if
    end for
    seasons.Sort()
    root = CreateObject("roSGNode", "ContentNode")
    if Type(r.info) = "roAssociativeArray" then root.description = toStr(r.info.plot)
    for each s in seasons
        sn = root.CreateChild("ContentNode")
        if s = 0
            sn.title = "Especiais"
        else
            sn.title = "Temporada " + s.ToStr()
        end if
        list = bySeason[s.ToStr()]
        list.SortBy("n")
        for each e in list
            en = sn.CreateChild("ContentNode")
            en.title = e.n.ToStr() + ". " + e.title
            en.SHORTDESCRIPTIONLINE1 = e.title
            en.description = e.plot
            en.url = e.url
            en.streamFormat = streamFormatOf(e.ext)
        end for
    end for
    if root.GetChildCount() = 0
        m.err = "nenhum episódio nesta série"
        return invalid
    end if
    return root
end function

' ---------- M3U comum (só TV ao vivo) ----------

function liveM3u(url as string) as dynamic
    if url = ""
        m.err = "nenhuma lista configurada"
        return invalid
    end if
    text = httpGet(url)
    if text = invalid then return invalid
    reGroup = CreateObject("roRegex", "group-title=" + Chr(34) + "([^" + Chr(34) + "]*)" + Chr(34), "i")
    reLogo = CreateObject("roRegex", "tvg-logo=" + Chr(34) + "([^" + Chr(34) + "]*)" + Chr(34), "i")
    reName = CreateObject("roRegex", "^#EXTINF:(?:[^" + Chr(34) + ",]*(?:" + Chr(34) + "[^" + Chr(34) + "]*" + Chr(34) + ")?)*,(.*)$", "i")
    root = CreateObject("roSGNode", "ContentNode")
    groups = {}
    info = ""
    for each raw in text.Split(Chr(10))
        line = raw.Trim()
        if line = ""
        else if UCase(Left(line, 7)) = "#EXTINF"
            info = line
        else if Left(line, 1) <> "#"
            name = line
            group = "Sem grupo"
            logo = ""
            if info <> ""
                mt = reName.Match(info)
                if mt.Count() > 1 and mt[1].Trim() <> "" then name = mt[1].Trim()
                mt = reGroup.Match(info)
                if mt.Count() > 1 and mt[1].Trim() <> "" then group = mt[1].Trim()
                mt = reLogo.Match(info)
                if mt.Count() > 1 then logo = mt[1]
            end if
            g = groups[group]
            if g = invalid
                g = root.CreateChild("ContentNode")
                g.title = group
                groups[group] = g
            end if
            ch = g.CreateChild("ContentNode")
            ch.title = name
            ch.url = line
            ch.streamFormat = streamFormatOf(extOf(line))
            ch.HDPosterUrl = logo
            ch.live = true
            info = ""
        end if
    end for
    if root.GetChildCount() = 0
        m.err = "a lista não tem nenhum canal"
        return invalid
    end if
    return root
end function
