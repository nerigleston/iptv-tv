' Funções comuns da cena e das tarefas.

function toStr(v as dynamic) as string
    t = Type(v)
    if t = "roString" or t = "String" then return v
    if t = "roInteger" or t = "Integer" or t = "roInt" or t = "LongInteger" or t = "roLongInteger" then return v.ToStr()
    if t = "roFloat" or t = "Float" or t = "roDouble" or t = "Double"
        if v = Int(v) then return Int(v).ToStr()
        return Str(v).Trim()
    end if
    return ""
end function

function extOf(url as string) as string
    path = url.Split("?")[0]
    parts = path.Split(".")
    if parts.Count() < 2 then return ""
    return LCase(parts[parts.Count() - 1])
end function

' Formato para o player do Roku; vazio deixa ele descobrir sozinho.
function streamFormatOf(ext as string) as string
    e = LCase(ext)
    if e = "m3u8" then return "hls"
    if e = "mp4" or e = "m4v" then return "mp4"
    if e = "mkv" then return "mkv"
    return ""
end function

function clockText(sec as integer) as string
    if sec < 0 then sec = 0
    h = Int(sec / 3600)
    mi = Int((sec mod 3600) / 60)
    s = sec mod 60
    if h > 0 then return h.ToStr() + ":" + pad2(mi) + ":" + pad2(s)
    return mi.ToStr() + ":" + pad2(s)
end function

function regRead(key as string, def as dynamic) as dynamic
    sec = CreateObject("roRegistrySection", "telvo")
    if not sec.Exists(key) then return def
    v = ParseJson(sec.Read(key))
    if v = invalid then return def
    return v
end function

sub regWrite(key as string, val as dynamic)
    sec = CreateObject("roRegistrySection", "telvo")
    sec.Write(key, FormatJson(val))
    sec.Flush()
end sub

function pad2(n as integer) as string
    return Right("0" + n.ToStr(), 2)
end function

' Escape simples para usuário e senha na URL (roUrlTransfer só existe nas tarefas).
function urlEnc(v as string) as string
    out = v.Replace("%", "%25")
    for each pair in [["&", "%26"], ["+", "%2B"], [" ", "%20"], ["#", "%23"], ["?", "%3F"], ["=", "%3D"], ["/", "%2F"]]
        out = out.Replace(pair[0], pair[1])
    end for
    return out
end function
