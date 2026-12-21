' Telvo para Roku: abre a cena principal e espera ela pedir para sair.
sub Main(args as dynamic)
    screen = CreateObject("roSGScreen")
    port = CreateObject("roMessagePort")
    screen.SetMessagePort(port)
    scene = screen.CreateScene("MainScene")
    screen.Show()
    scene.ObserveField("exitApp", port)
    while true
        msg = Wait(0, port)
        t = Type(msg)
        if t = "roSGScreenEvent"
            if msg.IsScreenClosed() then return
        else if t = "roSGNodeEvent"
            if msg.GetField() = "exitApp" then return
        end if
    end while
end sub
