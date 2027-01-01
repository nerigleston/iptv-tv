package dev.neri.iptv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

// "Quem está assistindo?" + gerenciar perfis (criar, renomear, trocar avatar, excluir).
@Composable
fun ProfilesScreen(vm: MainViewModel) {
    var managing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Profile?>(null) }
    BackHandler(enabled = editing != null || managing) {
        if (editing != null) {
            vm.pendingFocus = "profile:${editing!!.id.ifEmpty { "new" }}"
            editing = null
        } else {
            managing = false
        }
    }
    LaunchedEffect(Unit) { vm.pendingFocus = "profile:${vm.profile.id}" }

    Box(
        Modifier
            .fillMaxSize()
            .background(S.Bg)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(S.Accent.copy(alpha = 0.18f), Color.Transparent),
                        center = Offset(size.width / 2, size.height * 0.45f),
                        radius = size.width * 0.55f,
                    ),
                )
            },
    ) {
        TelvoLogo(Modifier.padding(start = 40.dp, top = 24.dp))
        val e = editing
        if (e != null) {
            ProfileEditor(vm, e) {
                vm.pendingFocus = "profile:${it ?: e.id.ifEmpty { "new" }}"
                editing = null
            }
            return@Box
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (managing) "Gerenciar perfis" else "Quem está assistindo?",
                style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.6).sp, color = S.Text),
            )
            Spacer(Modifier.height(36.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                vm.profiles.forEach { p ->
                    ProfileTile(vm, p, managing, active = p.id == vm.profile.id) {
                        if (managing) editing = p else vm.chooseProfile(p)
                    }
                }
                // Até 4 perfis: o "+ Adicionar perfil" é sempre o último card.
                if (vm.profiles.size < MAX_PROFILES) {
                    AddTile(vm) {
                        val n = vm.profiles.size
                        editing = Profile("", "", PROFILE_EMOJIS[(n + 2) % PROFILE_EMOJIS.size], n % PROFILE_COLORS.size)
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroButton(onClick = { managing = !managing }, style = HeroStyle.GLASS, modifier = Modifier.restorable(vm, "profiles:manage")) {
                    Text(if (managing) "✓  Concluído" else "✎  Gerenciar perfis")
                }
                if (!managing) {
                    HeroButton(onClick = vm::openSettings, style = HeroStyle.GLASS, modifier = Modifier.restorable(vm, "profiles:settings")) {
                        Text("⚙  Configurações")
                    }
                    vm.update?.let {
                        HeroButton(onClick = vm::installUpdate, style = HeroStyle.PRIMARY, modifier = Modifier.restorable(vm, "profiles:update")) {
                            Text(updateLabel(it))
                        }
                    }
                }
            }
            if (managing) {
                Spacer(Modifier.height(14.dp))
                Text("Cada perfil tem a própria Minha lista, favoritos e Continuar assistindo.", style = TextStyle(fontSize = 13.sp, color = S.Dim))
            }
        }
    }
}

@Composable
private fun ProfileTile(vm: MainViewModel, p: Profile, managing: Boolean, active: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(28.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(124.dp).restorable(vm, "profile:${p.id}").onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = shape)),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = S.Accent.copy(alpha = 0.5f), elevation = 18.dp)),
        ) {
            Box {
                ProfileAvatar(p, 124.dp)
                if (managing) {
                    Box(Modifier.size(124.dp).background(Color(0x88000000)), contentAlignment = Alignment.Center) {
                        Text("✎", style = TextStyle(fontSize = 34.sp, color = Color.White))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            p.name,
            style = TextStyle(fontSize = 16.sp, fontWeight = if (focused || active) FontWeight.Bold else FontWeight.Medium, color = if (focused) S.Text else S.Dim),
        )
    }
}

@Composable
private fun AddTile(vm: MainViewModel, onClick: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(124.dp).restorable(vm, "profile:new"),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0x0AFFFFFF), contentColor = S.Dim, focusedContainerColor = S.GlassFocus, focusedContentColor = S.Bg),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = shape)),
        ) {
            // Quadrado tracejado com o "+".
            Box(
                Modifier.fillMaxSize().drawBehind {
                    drawRoundRect(
                        color = Color(0x66FFFFFF),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
                        ),
                    )
                },
                contentAlignment = Alignment.Center,
            ) { Text("+", style = TextStyle(fontSize = 48.sp, fontWeight = FontWeight.Light)) }
        }
        Spacer(Modifier.height(12.dp))
        Text("Adicionar perfil", style = TextStyle(fontSize = 16.sp, color = S.Dim))
    }
}

// Editor: nome, avatar (emoji) e cor. onDone recebe o id para devolver o foco.
@Composable
private fun ProfileEditor(vm: MainViewModel, profile: Profile, onDone: (String?) -> Unit) {
    var name by remember { mutableStateOf(profile.name) }
    var emoji by remember { mutableStateOf(profile.emoji) }
    var color by remember { mutableStateOf(profile.color) }
    var kids by remember { mutableStateOf(profile.kids) }
    var confirmDelete by remember { mutableStateOf(false) }
    val isNew = profile.id.isEmpty()
    LaunchedEffect(Unit) { vm.pendingFocus = "editor:name" }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.Start, modifier = Modifier.width(680.dp)) {
            Text(if (isNew) "Novo perfil" else "Editar perfil", style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Black, color = S.Text))
            Spacer(Modifier.height(20.dp))
            Row {
                ProfileAvatar(profile.copy(emoji = emoji, color = color), 124.dp)
                Spacer(Modifier.width(28.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvTextField(name, { name = it }, label = "Nome", placeholder = "Nome do perfil", modifier = Modifier.width(420.dp).restorable(vm, "editor:name"))
                    Text("AVATAR", style = T.Label)
                    // Grade de avatares: o emoji sobre o gradiente escolhido.
                    PROFILE_EMOJIS.chunked(6).forEach { line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            line.forEach { em ->
                                SmallChoice(selected = em == emoji, onClick = { emoji = em }, size = 46) {
                                    ProfileAvatar(profile.copy(emoji = em, color = color), 38.dp)
                                }
                            }
                        }
                    }
                    Text("COR", style = T.Label)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PROFILE_COLORS.forEachIndexed { i, colors ->
                            SmallChoice(selected = i == color, onClick = { color = i }, circle = true) {
                                Box(Modifier.size(22.dp).background(Brush.linearGradient(colors), CircleShape))
                            }
                        }
                    }
                    TvRow(onClick = { kids = !kids }, modifier = Modifier.width(420.dp), radius = 8) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Perfil infantil", style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = S.Text))
                                Text("Só desenhos e categorias infantis, sem jogos", style = TextStyle(fontSize = 11.sp, color = S.Dim))
                            }
                            Text(if (kids) "Ligado" else "Desligado", style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (kids) S.Rating else S.Faint))
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroButton(onClick = {
                    vm.saveProfile(profile.id.ifEmpty { null }, name, emoji, color, kids)
                    onDone(if (isNew) vm.profiles.lastOrNull()?.id else profile.id)
                }, style = HeroStyle.PRIMARY, modifier = Modifier.restorable(vm, "editor:save")) { Text("Salvar") }
                HeroButton(onClick = { onDone(null) }, style = HeroStyle.GLASS) { Text("Cancelar") }
                if (!isNew && vm.profiles.size > 1) {
                    HeroButton(
                        onClick = {
                            if (confirmDelete) {
                                vm.deleteProfile(profile)
                                onDone("new")
                            } else confirmDelete = true
                        },
                        style = HeroStyle.GLASS,
                        modifier = Modifier.onFocusChanged { if (!it.isFocused) confirmDelete = false },
                    ) { Text(if (confirmDelete) "Confirmar exclusão" else "Excluir perfil", color = if (confirmDelete) S.LiveRed else Color.Unspecified) }
                }
            }
        }
    }
}

@Composable
private fun SmallChoice(selected: Boolean, onClick: () -> Unit, circle: Boolean = false, size: Int = 40, content: @Composable () -> Unit) {
    val shape = if (circle) CircleShape else RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = Modifier.size(size.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) S.Accent.copy(alpha = 0.25f) else Color(0x10FFFFFF),
            focusedContainerColor = Color(0x33FFFFFF),
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (selected) Border(BorderStroke(2.dp, S.Accent), shape = shape) else Border.None,
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = shape),
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}
