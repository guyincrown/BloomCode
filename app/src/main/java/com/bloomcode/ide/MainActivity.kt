package com.bloomcode.ide

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Purple = Color(0xFFB68CFF)
private val DarkBg = Color(0xFF09090D)
private val Panel = Color(0xFF15151C)
private val Muted = Color(0xFF858594)
private enum class Page { Home, Files, Editor, Terminal, Settings }
private data class ProjectFile(val file: File) { val name get() = file.name }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { BloomApp() }
    }
}

@Composable
private fun BloomApp() {
    val context = LocalContext.current
    val root = remember { File(context.filesDir, "workspace").apply { mkdirs() } }
    var page by remember { mutableStateOf(Page.Home) }
    var dark by remember { mutableStateOf(true) }
    var currentProject by remember { mutableStateOf("MyProject") }
    var currentFile by remember { mutableStateOf(File(root, "MyProject/index.html")) }
    var code by remember { mutableStateOf("<!doctype html>\n<html>\n  <head>\n    <title>BloomCode</title>\n  </head>\n  <body>\n    <h1>Hello, BloomCode!</h1>\n  </body>\n</html>") }
    var dirty by remember { mutableStateOf(false) }
    var terminalText by remember { mutableStateOf("BloomCode shell · app-private workspace\nType commands below. Android shell only; Node.js/npm are not bundled.\n") }
    var command by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var process by remember { mutableStateOf<Process?>(null) }
    val scope = rememberCoroutineScope()
    val files = remember(currentProject) {
        val dir = File(root, currentProject).apply { mkdirs() }
        if (!File(dir, "index.html").exists()) File(dir, "index.html").writeText(code)
        dir
    }
    val colors = if (dark) darkColorScheme(primary=Purple, background=DarkBg, surface=Panel, onBackground=Color(0xFFF5F3FA), onSurface=Color(0xFFF5F3FA), secondary=Color(0xFF69DCC4))
                 else lightColorScheme(primary=Color(0xFF7442C8), background=Color(0xFFF7F5FA), surface=Color.White, onBackground=Color(0xFF201B29), onSurface=Color(0xFF201B29))
    val inter = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_bold, FontWeight.Bold)
    )
    val type = Typography(
        bodyLarge = TextStyle(fontFamily=inter),
        bodyMedium = TextStyle(fontFamily=inter),
        bodySmall = TextStyle(fontFamily=inter),
        titleLarge = TextStyle(fontFamily=inter, fontWeight=FontWeight.SemiBold),
        titleMedium = TextStyle(fontFamily=inter, fontWeight=FontWeight.SemiBold),
        headlineSmall = TextStyle(fontFamily=inter, fontWeight=FontWeight.Bold)
    )
    MaterialTheme(colorScheme=colors, typography=type) {
        Surface(Modifier.fillMaxSize(), color=MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                TopBar(page, currentProject, dirty, onBack={ page=Page.Home }, onSave={
                    currentFile.parentFile?.mkdirs(); currentFile.writeText(code); dirty=false
                })
                AnimatedContent(page, transitionSpec={
                    (fadeIn() + slideInHorizontally { it/14 }).togetherWith(fadeOut() + slideOutHorizontally { -it/18 })
                }, label="page") { target ->
                    when(target) {
                        Page.Home -> HomeScreen(currentProject, onOpen={page=Page.Files}, onEditor={page=Page.Editor}, onTerminal={page=Page.Terminal}, onNew={
                            currentProject=it; File(root,it).mkdirs(); page=Page.Files
                        })
                        Page.Files -> FilesScreen(files, onOpen={ f ->
                            currentFile=f
                            code=runCatching { f.readText() }.getOrDefault("")
                            dirty=false; page=Page.Editor
                        }, onNew={ name ->
                            val f=File(files,name)
                            f.parentFile?.mkdirs(); if(!f.exists()) f.writeText("")
                        }, onTerminal={page=Page.Terminal})
                        Page.Editor -> EditorScreen(currentFile.name, code, dirty, onCode={code=it;dirty=true}, onTerminal={page=Page.Terminal})
                        Page.Terminal -> TerminalScreen(terminalText, command, running, onCommand={command=it}, onRun={
                            val cmd=command.trim()
                            if(cmd.isNotEmpty()) {
                                terminalText += "\n$ $cmd\n"; command=""; running=true
                                scope.launch {
                                    val result=withContext(Dispatchers.IO) {
                                        try {
                                            val p=ProcessBuilder("/system/bin/sh","-c",cmd).directory(files).redirectErrorStream(true).start()
                                            process=p
                                            val out=p.inputStream.bufferedReader().readText()
                                            val exit=p.waitFor()
                                            "$out\n[exit $exit]"
                                        } catch(e:Exception) { "Command failed: ${e.message}\n[exit -1]" }
                                    }
                                    terminalText += result + "\n"; running=false; process=null
                                }
                            }
                        }, onStop={ process?.destroyForcibly(); running=false; terminalText += "\n[process stopped]\n" })
                        Page.Settings -> SettingsScreen(dark, onDark={dark=it})
                    }
                }
                Spacer(Modifier.weight(1f))
                BottomNav(page, onSelect={page=it})
            }
        }
    }
}

@Composable private fun TopBar(page:Page, project:String, dirty:Boolean, onBack:()->Unit, onSave:()->Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp, vertical=12.dp), verticalAlignment=Alignment.CenterVertically) {
        if(page==Page.Home) {
            Text("Bloom", fontSize=25.sp, fontWeight=FontWeight.Bold, letterSpacing=(-1).sp)
            Text("Code", fontSize=25.sp, fontWeight=FontWeight.Bold, color=Purple, letterSpacing=(-1).sp)
        } else {
            IconButton(onClick=onBack) { Icon(Icons.Rounded.ArrowBack, null) }
            Column(Modifier.weight(1f)) {
                Text(when(page){Page.Files->"Files";Page.Editor->"Editor";Page.Terminal->"Terminal";Page.Settings->"Settings";else->"BloomCode"}, fontSize=19.sp, fontWeight=FontWeight.SemiBold)
                Text(project, color=Muted, fontSize=11.sp)
            }
        }
        if(page==Page.Editor) {
            if(dirty) Text("Unsaved", color=Purple, fontSize=11.sp, modifier=Modifier.padding(end=8.dp))
            IconButton(onClick=onSave) { Icon(Icons.Rounded.Save, "Save", tint=Purple) }
        } else if(page==Page.Home) Icon(Icons.Rounded.Code, null, tint=Purple, modifier=Modifier.size(28.dp))
    }
}

@Composable private fun HomeScreen(project:String, onOpen:()->Unit, onEditor:()->Unit, onTerminal:()->Unit, onNew:(String)->Unit) {
    var show by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("MyProject") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("Your workspace", color=Muted, fontSize=13.sp)
        Text("Build something.", fontSize=29.sp, fontWeight=FontWeight.Bold, letterSpacing=(-1).sp)
        Spacer(Modifier.height(22.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFF38245B),Color(0xFF171A30)))).clickable(onClick=onOpen).padding(20.dp)) {
            Column {
                Row(verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Rounded.FolderOpen,null,tint=Purple); Spacer(Modifier.width(8.dp)); Text("CURRENT PROJECT", color=Color(0xFFCDC1E8), fontSize=11.sp, fontWeight=FontWeight.Bold) }
                Spacer(Modifier.height(10.dp)); Text(project, color=Color.White, fontSize=23.sp, fontWeight=FontWeight.SemiBold)
                Text("Open project files", color=Color(0xFFBDB8CB), fontSize=13.sp)
                Spacer(Modifier.height(18.dp)); Text("Open workspace  →", color=Purple, fontWeight=FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(22.dp))
        Text("QUICK ACCESS", color=Muted, fontSize=11.sp, fontWeight=FontWeight.Bold, letterSpacing=1.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            QuickCard("Editor","Code files",Icons.Rounded.Code,Modifier.weight(1f),onEditor)
            QuickCard("Terminal","Run shell commands",Icons.Rounded.Terminal,Modifier.weight(1f),onTerminal)
        }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Projects", fontSize=18.sp, fontWeight=FontWeight.SemiBold, modifier=Modifier.weight(1f))
            TextButton(onClick={show=true}) { Icon(Icons.Rounded.Add,null); Text("New") }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick=onOpen).padding(16.dp), verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Rounded.Folder, null, tint=Purple); Spacer(Modifier.width(12.dp)); Column { Text(project,fontWeight=FontWeight.SemiBold); Text("Private app storage",fontSize=12.sp,color=Muted) }; Spacer(Modifier.weight(1f)); Icon(Icons.Rounded.ChevronRight,null,tint=Muted)
        }
        Spacer(Modifier.height(24.dp))
        Text("Runtime availability", fontWeight=FontWeight.SemiBold, fontSize=17.sp)
        Spacer(Modifier.height(8.dp))
        InfoRow("HTML / CSS / JS preview","Not implemented")
        InfoRow("Python / Java / C / C++ / Kotlin","Editor only")
        InfoRow("Node.js / npm / Discord.js","Not bundled")
        InfoRow("Git / GitHub","Not implemented")
        if(show) AlertDialog(onDismissRequest={show=false}, title={Text("New project")}, text={OutlinedTextField(name,{name=it},label={Text("Project name")},singleLine=true)}, confirmButton={TextButton(onClick={show=false;onNew(name.trim().ifBlank{"Project"})}){Text("Create")}}, dismissButton={TextButton(onClick={show=false}){Text("Cancel")}})
    }
}
@Composable private fun QuickCard(title:String, subtitle:String, icon:androidx.compose.ui.graphics.vector.ImageVector, modifier:Modifier, click:()->Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick=click).padding(16.dp)) {
        Icon(icon,null,tint=Purple,modifier=Modifier.size(24.dp)); Spacer(Modifier.height(18.dp)); Text(title,fontWeight=FontWeight.SemiBold); Text(subtitle,fontSize=11.sp,color=Muted)
    }
}
@Composable private fun InfoRow(title:String,status:String) {
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) { Text(title,fontSize=13.sp,modifier=Modifier.weight(1f)); Text(status,fontSize=11.sp,color=Muted) }
}
@Composable private fun FilesScreen(dir:File,onOpen:(File)->Unit,onNew:(String)->Unit,onTerminal:()->Unit) {
    var add by remember { mutableStateOf(false) }; var filename by remember { mutableStateOf("script.js") }; var refresh by remember { mutableIntStateOf(0) }
    val list=remember(refresh,dir){dir.walkTopDown().filter{it.isFile}.toList()}
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) { Text(dir.name,fontWeight=FontWeight.SemiBold,fontSize=18.sp,modifier=Modifier.weight(1f)); IconButton(onClick={add=true}){Icon(Icons.Rounded.Add,"New file",tint=Purple)}; IconButton(onClick=onTerminal){Icon(Icons.Rounded.Terminal,"Terminal")} }
        Text("PROJECT EXPLORER",color=Muted,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp,modifier=Modifier.padding(vertical=10.dp))
        if(list.isEmpty()) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(Icons.Rounded.InsertDriveFile,null,tint=Muted,modifier=Modifier.size(36.dp));Text("No files yet",color=Muted);Text("Create a file to start coding",fontSize=12.sp,color=Muted)}}
        else LazyColumn { items(list){f-> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable{onOpen(f)}.padding(14.dp),verticalAlignment=Alignment.CenterVertically){Icon(fileIcon(f.extension),null,tint=Purple);Spacer(Modifier.width(12.dp));Column{Text(f.name,fontSize=14.sp,fontWeight=FontWeight.Medium);Text(f.parentFile?.relativeTo(dir)?.path ?: dir.name,fontSize=10.sp,color=Muted)};Spacer(Modifier.weight(1f));Icon(Icons.Rounded.ChevronRight,null,tint=Muted)} } }
    }
    if(add) AlertDialog(onDismissRequest={add=false},title={Text("Create file")},text={OutlinedTextField(filename,{filename=it},label={Text("File name")})},confirmButton={TextButton(onClick={onNew(filename);refresh++;add=false}){Text("Create")}},dismissButton={TextButton(onClick={add=false}){Text("Cancel")}})
}
private fun fileIcon(ext:String)=when(ext.lowercase()){ "html","htm"->Icons.Rounded.Language; "js","ts"->Icons.Rounded.Code; "py"->Icons.Rounded.Terminal; "kt","java"->Icons.Rounded.Code; else->Icons.Rounded.InsertDriveFile }
@Composable private fun EditorScreen(filename:String,code:String,dirty:Boolean,onCode:(String)->Unit,onTerminal:()->Unit) {
    var search by remember { mutableStateOf(false) }; var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal=12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Surface(color=MaterialTheme.colorScheme.surface,shape=RoundedCornerShape(topStart=12.dp,topEnd=12.dp)){Row(Modifier.padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){Icon(fileIcon(filename.substringAfterLast('.', "")),null,tint=Purple,modifier=Modifier.size(16.dp));Spacer(Modifier.width(8.dp));Text(filename,fontSize=12.sp);if(dirty)Text(" •",color=Purple)}}
            Spacer(Modifier.weight(1f)); IconButton(onClick={search=!search}){Icon(Icons.Rounded.Search,"Find")};IconButton(onClick=onTerminal){Icon(Icons.Rounded.Terminal,"Terminal")}
        }
        if(search) OutlinedTextField(query,{query=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Find in file")})
        Row(Modifier.fillMaxSize().clip(RoundedCornerShape(bottomStart=14.dp,bottomEnd=14.dp)).background(Color(0xFF101016)).padding(top=12.dp)) {
            val lines=code.count{it=='\n'}+1
            Column(Modifier.width(42.dp).fillMaxHeight().padding(end=8.dp),horizontalAlignment=Alignment.End) {
                repeat(lines){Text("${it+1}",color=Color(0xFF626273),fontFamily=FontFamily.Monospace,fontSize=12.sp,lineHeight=21.sp)}
            }
            BasicTextField(value=code,onValueChange=onCode,modifier=Modifier.weight(1f).fillMaxHeight().padding(end=10.dp),textStyle=TextStyle(color=Color(0xFFE4E1ED),fontFamily=FontFamily.Monospace,fontSize=13.sp,lineHeight=21.sp),cursorBrush=SolidColor(Purple),visualTransformation=SyntaxTransform(filename))
        }
    }
}
private class SyntaxTransform(private val filename:String):VisualTransformation {
    override fun filter(text:AnnotatedString):TransformedText {
        val out=buildAnnotatedString {
            append(text)
            val lang=filename.substringAfterLast('.',"").lowercase()
            val keywords=when(lang){"js","ts","jsx","tsx"->"const|let|var|function|return|if|else|class|new|async|await|import|export|from";"py"->"def|return|if|elif|else|class|import|from|for|while|in|True|False|None";"html","htm"->"html|head|body|div|span|script|style|title";"kt","java"->"fun|val|var|class|object|return|if|else|when|import|package|public|private";"css"->"color|background|display|flex|margin|padding|width|height";else->""}
            if(keywords.isNotEmpty()) Regex("\\b($keywords)\\b").findAll(text.text).forEach { addStyle(SpanStyle(color=Color(0xFFC69BFF),fontWeight=FontWeight.SemiBold),it.range.first,it.range.last+1) }
            Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'").findAll(text.text).forEach { addStyle(SpanStyle(color=Color(0xFF9ED7B2)),it.range.first,it.range.last+1) }
            Regex("//[^\\n]*|#[^\\n]*").findAll(text.text).forEach { addStyle(SpanStyle(color=Color(0xFF77778A)),it.range.first,it.range.last+1) }
        }
        return TransformedText(out,OffsetMapping.Identity)
    }
}
@Composable private fun TerminalScreen(output:String,command:String,running:Boolean,onCommand:(String)->Unit,onRun:()->Unit,onStop:()->Unit) {
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically){Text("Shell",fontSize=18.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f));Text(if(running)"PROCESS RUNNING" else "READY",fontSize=10.sp,color=if(running)Color(0xFF6ED6A7) else Muted)}
        Spacer(Modifier.height(10.dp))
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF101016)).padding(12.dp)) {
            Text(output,fontFamily=FontFamily.Monospace,fontSize=11.sp,lineHeight=17.sp,color=Color(0xFFD4D0DF),modifier=Modifier.verticalScroll(rememberScrollState()))
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment=Alignment.CenterVertically) {
            OutlinedTextField(command,onCommand,modifier=Modifier.weight(1f),singleLine=true,placeholder={Text("Enter shell command…",fontSize=12.sp)},keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),shape=RoundedCornerShape(14.dp))
            Spacer(Modifier.width(8.dp))
            IconButton(onClick=if(running)onStop else onRun,modifier=Modifier.size(50.dp).background(Purple,RoundedCornerShape(15.dp))){Icon(if(running)Icons.Rounded.Stop else Icons.Rounded.PlayArrow,null,tint=Color.Black)}
        }
        Text("Commands execute in BloomCode's private workspace using Android's system shell.",fontSize=10.sp,color=Muted,modifier=Modifier.padding(top=8.dp))
    }
}
@Composable private fun SettingsScreen(dark:Boolean,onDark:(Boolean)->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Appearance",fontSize=18.sp,fontWeight=FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().padding(vertical=16.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Dark theme");Text("Use the dark BloomCode palette",fontSize=12.sp,color=Muted)};Switch(dark,onDark)}
        HorizontalDivider(color=MaterialTheme.colorScheme.outline.copy(alpha=.2f))
        Spacer(Modifier.height(18.dp));Text("Editor",fontSize=18.sp,fontWeight=FontWeight.SemiBold)
        InfoRow("Font","Monospace")
        InfoRow("Font size","13 sp")
        InfoRow("Line numbers","On")
        InfoRow("Word wrap","Off")
        Spacer(Modifier.height(20.dp));Text("About",fontSize=18.sp,fontWeight=FontWeight.SemiBold)
        Text("BloomCode 0.1.0 · Developer IsDivReal",fontSize=13.sp,color=Muted,modifier=Modifier.padding(top=8.dp))
    }
}
@Composable private fun BottomNav(page:Page,onSelect:(Page)->Unit) {
    val items=listOf(Page.Home to Icons.Rounded.Home,Page.Files to Icons.Rounded.Folder,Page.Editor to Icons.Rounded.Code,Page.Terminal to Icons.Rounded.Terminal,Page.Settings to Icons.Rounded.Settings)
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface).padding(5.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
        items.forEach { (p,icon) ->
            val selected=page==p
            Row(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if(selected)Purple.copy(alpha=.18f) else Color.Transparent).clickable { onSelect(p) }.padding(vertical=11.dp),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                Icon(icon,null,tint=if(selected)Purple else Muted,modifier=Modifier.size(19.dp))
            }
        }
    }
}
