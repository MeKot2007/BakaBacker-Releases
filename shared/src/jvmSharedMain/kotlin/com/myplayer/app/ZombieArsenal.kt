package com.myplayer.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

private val ice = Color(0xFF76DAFF)
private val scarlet = Color(0xFFFF5360)

private data class Gear(val gun: ZombieWeaponDef?, val armor: ZombieArmorDef?, val tier: ZombieItemTier, val level: Int) {
    val title get() = gun?.title ?: armor!!.title
    val kind get() = gun?.category?.title ?: armor!!.slot.title
    @Composable fun Art(modifier: Modifier) {
        if (gun != null) ZombieWeaponSideArt(gun, tier, modifier)
        else ZombieArmorArt(armor!!, modifier)
    }
}

@Composable
private fun RailTitle(title: String) {
    Box(Modifier.fillMaxWidth().height(26.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val brush = Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFAE1426), Color.Transparent))
            for (i in 0..7) {
                val y = size.height * (i + .5f) / 8
                drawLine(brush, Offset(0f,y),Offset(size.width,y),size.height/14)
            }
        }
        Text(title, fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

@Composable
private fun GearRing(item: Gear?, caption: String, selected: Boolean, diameter: Dp, modifier: Modifier, click: () -> Unit) {
    val tint = if (selected) scarlet else item?.tier?.color ?: Color(0xFF657079)
    Column(modifier.fillMaxWidth().clickable(onClick = click), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(diameter), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(diameter)) {
                val r = size.minDimension * .44f
                drawCircle(Brush.radialGradient(listOf(Color.Black, tint.copy(alpha = if (selected) .34f else .09f))),r)
                for (i in 0..1) {
                    drawArc(tint, -72f + i*180, 144f, false, center - Offset(r,r), Size(r*2,r*2), style = Stroke(if (selected) 3.dp.toPx() else 1.5.dp.toPx()))
                }
                drawCircle(tint.copy(alpha = .55f),r*.88f,style = Stroke(1.dp.toPx()))
            }
            if (item != null) {
                item.Art(Modifier.widthIn(max = diameter * 1.32f).fillMaxWidth().height(diameter * .59f))
                Text(item.level.toString(), modifier = Modifier.align(Alignment.TopCenter)
                    .background(Color(0xFF110D11),CircleShape).border(1.dp,tint,CircleShape).padding(horizontal=6.dp,vertical=1.dp),
                    color=Color.White,fontWeight=FontWeight.Bold,fontSize=10.sp)
            } else Text("+", color = tint, fontSize = 22.sp)
        }
        Text(caption,color = if (selected) Color.White else Color(0xFFD4C8CB),fontSize = 10.sp,
            fontWeight = FontWeight.Bold,maxLines = 1,overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ArsenalEquipment(profile: ZombiePlayerProfile, guns: Boolean, save: (ZombiePlayerProfile) -> Unit) {
    val cls = profile.selectedClass
    val inventory = remember(profile,guns) {
        if (guns) profile.unlockedWeapons.map { Gear(it,null,profile.weaponTier(it),profile.weaponLevel(it)) }
            .sortedWith(compareByDescending<Gear>{ it.gun!!.isCompatibleWith(cls) }.thenByDescending { it.tier.ordinal }.thenBy { it.gun!!.ordinal })
        else profile.unlockedArmors.sortedBy { it.ordinal }.map { Gear(null,it,it.tier,profile.armorLevel(it)) }
    }
    var gun by remember(cls) { mutableStateOf(profile.primaryEquippedWeapon()) }
    var armor by remember { mutableStateOf<ZombieArmorDef?>(null) }
    val chosen = inventory.firstOrNull { if (guns) it.gun == gun else it.armor == armor } ?: inventory.firstOrNull()
    val slots = if (guns) ZombiePlayerProfile.normalizeEquippedSlots(profile.equippedWeapons,profile.unlockedWeapons,cls,autoFillCompatible=false)
        .map { w -> inventory.find { it.gun == w } }
        else ZombieArmorSlot.entries.map { slot -> inventory.find { it.armor == profile.equippedArmor[slot] } }
    // Reserve room above the first selection without duplicating any inventory entries.
    val rail = remember(inventory) {
        if (inventory.size < 5) inventory else inventory.takeLast(2) + inventory.dropLast(2)
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = rail.indexOf(chosen).coerceAtLeast(0))
    LaunchedEffect(chosen?.title,guns) {
        if (chosen != null) list.animateScrollToItem(rail.indexOf(chosen))
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF090609)).clip(RoundedCornerShape(8.dp))) {
        val panelHeight = maxHeight
        val tight = panelHeight < 360.dp || maxWidth < 720.dp
        val ring = (maxHeight / 5f).coerceIn(48.dp,116.dp)
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.radialGradient(listOf(Color(0xFF601016),Color(0xFF22090E),Color(0xFF070609)),radius = w*.58f))
            val origin = Offset(-w*.26f,h*.5f)
            for(i in 0..3) drawCircle(scarlet.copy(alpha=.21f),w*(.448f+i*.014f),origin,style=Stroke(1.dp.toPx()))
            for(i in -22..22) {
                val a = i*.033f
                val dir = Offset(cos(a),sin(a))
                drawLine(scarlet.copy(alpha=.42f),origin+dir*w*.44f,origin+dir*w*(if(i%5==0) .426f else .434f),2f)
            }
            for(i in 0..80) drawLine(Color.Black.copy(alpha=.13f),Offset(0f,h*i/80),Offset(w,h*i/80))
        }
        Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(.26f)) {
                RailTitle("ИНВЕНТАРЬ")
                val pad = ((panelHeight-26.dp-ring-18.dp)/2).coerceAtLeast(0.dp)
                LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(vertical=pad),
                    verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(rail,key={ _, item -> item.title }) { index, item ->
                        GearRing(item,item.gun?.shortTitle ?: item.title.substringAfter("«").removeSuffix("»"),item==chosen,ring,
                            Modifier.graphicsLayer {
                                val info = list.layoutInfo
                                val row = info.visibleItemsInfo.firstOrNull { it.index==index }
                                val delta = if(row==null) 0f else (row.offset + row.size/2f - (info.viewportStartOffset+info.viewportEndOffset)/2f) / info.viewportSize.height.coerceAtLeast(1)
                                translationX = size.width*(.13f - delta*delta*1.12f)
                                alpha = if(item==chosen) 1f else .74f
                            }.testTag("inventory-"+item.title)) {
                            if (guns) gun = item.gun else armor = item.armor
                        }
                    }
                }
            }
            Column(Modifier.weight(.49f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical=4.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(if(tight) 4.dp else 9.dp,Alignment.CenterVertically)) {
                Text("${cls.title}    /    ${profile.credits} кр.    ·    ${profile.materials} мат.",color=ice,fontSize=11.sp,fontWeight=FontWeight.Bold)
                if(chosen==null) {
                    if(guns) ZombieWeaponSideArt(null,modifier=Modifier.fillMaxWidth().height(72.dp))
                    else ZombieArmorArt(ZombieArmorSlot.VEST,ZombieItemTier.STANDARD,Modifier.size(78.dp).graphicsLayer { alpha=.38f })
                    Text(if(guns) "Нет оружия" else "Нет брони",fontSize=17.sp,color=Color.White,fontWeight=FontWeight.Bold)
                    Text(when {
                        profile.cases.isNotEmpty() -> "Откройте кейс во вкладке «Кейсы»."
                        profile.needsStarterCase() -> "Пройдите первую волну, чтобы получить полевой кейс."
                        else -> "Побеждайте боссов на каждой пятой волне."
                    },color=Color.LightGray,fontSize=12.sp)
                } else key(chosen.title) {
                    GearInspector(chosen,profile,slots,tight,save)
                }
            }
            Column(Modifier.weight(.25f)) {
                RailTitle("ЭКИПИРОВКА")
                val d = ((panelHeight-30.dp)/slots.size-18.dp).coerceIn(44.dp,120.dp)
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.SpaceEvenly) {
                    slots.forEachIndexed { index,item ->
                        val label = if(guns) "Слот ${index+1}" else ZombieArmorSlot.entries[index].title
                        GearRing(item,label,item!=null && item==chosen,d,Modifier.testTag("equipped-$index")) {
                            if(item!=null) {
                                if(guns) gun=item.gun else armor=item.armor
                            } else if (guns) chosen?.gun?.let { save(profile.equipWeaponSlot(index,it)) }
                            else chosen?.armor?.takeIf { it.slot.ordinal==index }?.let { save(profile.equipArmor(it)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Gauge(label:String,value:String,fraction:Float) {
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(.33f),color=Color.White,fontSize=11.sp,maxLines=1)
        Canvas(Modifier.weight(.45f).height(9.dp)) {
            val step=size.width/12
            for(i in 0..11) drawRect(if(i < (fraction*12).roundToInt()) ice else Color(0xFF39343F),
                Offset(i*step,0f),Size(step*.82f,size.height))
        }
        Text(value,Modifier.weight(.22f),color=ice,fontWeight=FontWeight.Bold,fontSize=11.sp,
            textAlign=androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
private fun GearAction(text:String,modifier:Modifier,tint:Color=ice,enabled:Boolean=true,click:()->Unit) {
    Box(modifier.heightIn(min=36.dp).clip(RoundedCornerShape(6.dp))
        .background(if(enabled) tint.copy(alpha=.14f) else Color(0xFF19131B))
        .border(1.dp,tint.copy(alpha=if(enabled) .9f else .38f),RoundedCornerShape(6.dp))
        .clickable(enabled=enabled,onClick=click).padding(horizontal=4.dp,vertical=5.dp), contentAlignment=Alignment.Center) {
        Text(text,color=if(enabled) Color.White else Color(0xFFAEA9B0),fontSize=11.sp,
            textAlign=androidx.compose.ui.text.style.TextAlign.Center,fontWeight=FontWeight.Bold)
    }
}

@Composable
private fun GearInspector(item:Gear, profile:ZombiePlayerProfile, slots:List<Gear?>, tight:Boolean, save:(ZombiePlayerProfile)->Unit) {
    val w=item.gun
    val a=item.armor
    val tier=item.tier
    val level=item.level
    val price=w?.upgradeCost(level) ?: a!!.upgradeCost(level)
    var confirm by remember { mutableStateOf(false) }
    Text(item.title,color=Color.White,fontSize=if(tight) 15.sp else 20.sp,fontWeight=FontWeight.Black,
        textAlign=androidx.compose.ui.text.style.TextAlign.Center)
    Text("${item.kind}   /   ${tier.title.uppercase()}   /   Ур. $level",color=tier.color,fontSize=12.sp,fontWeight=FontWeight.Bold)
    val h=if(tight) 69.dp else 137.dp
    item.Art(if(w!=null) Modifier.fillMaxWidth().height(h) else Modifier.size(h))
    if(w!=null) {
        val d=w.effectiveDamage(tier,level).roundToInt()
        val rpm=(60f/w.effectiveFireInterval(tier,level)).roundToInt()
        val mag=w.effectiveMagSize(tier,level)
        Gauge("Урон",if(w.pellets>1) "$d×${w.pellets}" else "$d",d*w.pellets/240f)
        Gauge("Выстр./мин","$rpm",rpm/1000f)
        Gauge("Магазин","$mag",mag/100f)
        Text("Урон/с  ${w.effectiveDps(tier,level).roundToInt()}   ·   Перезарядка  ${(w.effectiveReloadSec(tier,level)*10).roundToInt()/10f} с",
            color=Color.LightGray,fontSize=11.sp)
        if(w.isCompatibleWith(profile.selectedClass)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                repeat(3) { i ->
                    val here = slots[i]==item
                    GearAction(if(here) "Снять · ${i+1}" else "Слот ${i+1}",Modifier.weight(1f),if(here) scarlet else ice) {
                        save(profile.equipWeaponSlot(i,if(here) null else w))
                    }
                }
            }
        } else Text("Доступно для ${w.category.allowedClasses.joinToString { it.title }}",color=Color(0xFFFFBF76),fontSize=12.sp)
    } else if(a!=null) {
        fun pct(v:Float)="+${(v*100).roundToInt()}%"
        when(a.slot) {
            ZombieArmorSlot.HELMET -> {
                Gauge("Крит",pct(a.effectiveCrit(level)),a.effectiveCrit(level)/.22f)
                Gauge("Радар","+${a.effectiveRadarBonus(level).roundToInt()}",a.effectiveRadarBonus(level)/300f)
            }
            ZombieArmorSlot.VEST -> {
                Gauge("Защита",pct(a.effectiveArmor(level)),a.effectiveArmor(level)/.36f)
                Gauge("Здоровье","+${a.effectiveHpBonus(level)}",a.effectiveHpBonus(level)/125f)
            }
            ZombieArmorSlot.GLOVES -> {
                Gauge("Зарядка",pct(a.effectiveReloadBonus(level)),a.effectiveReloadBonus(level)/.45f)
                Gauge("Темп",pct(a.effectiveFireRateBonus(level)),a.effectiveFireRateBonus(level)/.22f)
            }
            ZombieArmorSlot.BOOTS -> {
                Gauge("Скорость",pct(a.effectiveSpeedBonus(level)),a.effectiveSpeedBonus(level)/.4f)
                Gauge("Откат рывка","−${(a.effectiveDashReduction(level)*100).roundToInt()}%",a.effectiveDashReduction(level)/.45f)
            }
        }
        val equipped = profile.equippedArmor[a.slot]==a
        GearAction(if(equipped) "Снять" else "Надеть",Modifier.fillMaxWidth()) {
            save(if(equipped) profile.unequipArmor(a.slot) else profile.equipArmor(a))
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        GearAction(if(level>=ZOMBIE_MAX_ITEM_LEVEL) "Макс. уровень" else "Улучшить · $price кр.",Modifier.weight(1f),
            enabled=level<ZOMBIE_MAX_ITEM_LEVEL && profile.credits>=price) {
            (if(w!=null) profile.upgradeWeapon(w) else profile.upgradeArmor(a!!))?.let(save)
        }
        val next=tier.nextTier()
        if(w!=null && next!=null) GearAction("${next.badge} · ${next.upgradeCostCredits} кр. + ${next.upgradeCostMaterials} мат.",
            Modifier.weight(1f),next.color,profile.credits>=next.upgradeCostCredits && profile.materials>=next.upgradeCostMaterials) {
            profile.upgradeWeaponTier(w)?.let(save)
        }
    }
    if(w!=null) {
        val gain=min(tier.dismantleMaterials,999_999-profile.materials)
        GearAction("Разобрать · +$gain мат.",Modifier.fillMaxWidth().testTag("gun-scrap"),scarlet) { confirm=true }
        if(confirm) {
            val warn = when {
                slots.count { it!=null }==1 && item in slots -> " Вы останетесь с кулаками."
                item in slots -> " Оружие будет снято со слота."
                else -> ""
            }
            AlertDialog(onDismissRequest={confirm=false},
                title={Text("Разобрать ${w.title}?")},
                text={Text("Вы получите $gain мат. Оружие и все его улучшения будут потеряны.$warn Отменить разбор нельзя.")},
                dismissButton={OutlinedButton(onClick={confirm=false}) {Text("Отмена")}},
                confirmButton={Button(modifier=Modifier.testTag("gun-scrap-confirm"),onClick={
                    confirm=false
                    profile.dismantleWeapon(w)?.let(save)
                },colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFAF2135))) {Text("Разобрать",color=Color.White)}})
        }
    }
}
