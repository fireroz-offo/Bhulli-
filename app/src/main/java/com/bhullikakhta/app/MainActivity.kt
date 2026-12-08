package com.bhullikakhta.app

import android.app.Application
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.delay
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode

class MainActivity : FragmentActivity() {
    private val locked = mutableStateOf(true)
    override fun onStop() { super.onStop(); locked.value = true } // auto-lock when app leaves foreground
    override fun onCreate(s: Bundle?) { super.onCreate(s); setContent { BhulliTheme { Root(this, locked) } } }
}

class MainVm(app: Application) : AndroidViewModel(app) {
    val repo = Repo(Db.get(app)); private val d = repo.dao
    private fun <T> Flow<T>.st(i: T) = stateIn(viewModelScope, SharingStarted.Eagerly, i)
    val customers = d.customers().st(emptyList()); val txns = d.txns().st(emptyList())
    val sales = d.sales().st(emptyList()); val entries = d.entries().st(emptyList()); val audits = d.auditCount().st(0)
    fun go(b: suspend () -> Unit) { viewModelScope.launch { b() } }
    fun io(b: () -> String) { viewModelScope.launch(Dispatchers.IO) { val m = try { b() } catch (e: Exception) { "Failed: ${e.message}" }
        withContext(Dispatchers.Main) { Toast.makeText(getApplication(), m, Toast.LENGTH_LONG).show() } } }
}

@Composable fun Root(a: FragmentActivity, locked: MutableState<Boolean>) {
    val sec = remember { Sec(a) }; var setup by remember { mutableStateOf(sec.isSetup) }
    var splash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(1300); splash = false }
    when {
        splash -> Box(Modifier.fillMaxSize().background(Navy), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.logo), "BHULLI KA KHTA", Modifier.fillMaxWidth(0.8f))
        }
        !setup -> SetupScreen(sec) { setup = true; locked.value = false }
        locked.value -> LockScreen(a, sec) { locked.value = false }
        else -> MainScreen(sec, locked)
    }
}

@Composable fun Stat(l: String, v: String, m: Modifier, c: Color = Color.Unspecified) = Card(modifier = m) {
    Column(Modifier.padding(12.dp)) { Text(l, style = MaterialTheme.typography.labelMedium); Text(v, style = MaterialTheme.typography.titleMedium, color = c, fontWeight = FontWeight.Bold) }
}
@Composable fun StatRow(a: Triple<String, String, Color>, b: Triple<String, String, Color>) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Stat(a.first, a.second, Modifier.weight(1f), a.third); Stat(b.first, b.second, Modifier.weight(1f), b.third)
}
fun st(l: String, v: String, c: Color = Color.Unspecified) = Triple(l, v, c)

@Composable fun ItemRow(title: String, sub: String, right: String, rc: Color = Color.Unspecified, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Card(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold); if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall) }
            Text(right, color = rc, fontWeight = FontWeight.Bold); trailing?.invoke()
        }
    }
}

@Composable fun MainScreen(sec: Sec, locked: MutableState<Boolean>) {
    val vm: MainVm = viewModel(); val ctx = LocalContext.current
    val customers by vm.customers.collectAsState(); val txns by vm.txns.collectAsState()
    val sales by vm.sales.collectAsState(); val entries by vm.entries.collectAsState(); val audits by vm.audits.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }; var open by rememberSaveable { mutableStateOf<String?>(null) }
    var dlg by remember { mutableStateOf("") }; var editing by remember { mutableStateOf<Customer?>(null) }
    var lastBackup by remember { mutableLongStateOf(sec.lastBackup) }
    val cur = customers.firstOrNull { it.id == open }
    BackHandler(cur != null) { open = null }
    val pending = txns.count { it.syncStatus == "PENDING" } + sales.count { it.syncStatus == "PENDING" } + entries.count { it.syncStatus == "PENDING" } + customers.count { it.syncStatus == "PENDING" }

    Scaffold(bottomBar = {
        if (cur == null) NavigationBar {
            listOf("Home" to Icons.Filled.Home, "Customers" to Icons.Filled.Person, "Sales" to Icons.Filled.ShoppingCart, "Money" to Icons.Filled.List, "More" to Icons.Filled.Settings)
                .forEachIndexed { i, (l, ic) -> NavigationBarItem(tab == i, { tab = i }, { Icon(ic, l) }, label = { Text(l, maxLines = 1) }) }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (cur != null) {
                var confirm by remember { mutableStateOf(false) }
                val my = txns.filter { it.customerId == cur.id }; val b = bal(cur, txns)
                LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Text(cur.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); Text("${cur.mobile}  ${cur.address}\n${cur.notes}") }
                    item { StatRow(st("Opening", money(cur.openingBalance)), st("Current balance", money(b) + if (b < 0) " (advance)" else "", if (b > 0) Red else Emerald)) }
                    item { StatRow(st("Total Udhaar", money(my.sumOf { if (it.type == "UDHAAR") it.amount else if (it.type == "REV_UDHAAR") -it.amount else 0L })),
                        st("Total Received", money(my.sumOf { if (it.type == "PAYMENT") it.amount else if (it.type == "REV_PAYMENT") -it.amount else 0L }))) }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ dlg = "udhaar" }) { Text("Add Udhaar") }; Button({ dlg = "pay" }) { Text("Receive") }
                    } }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ vm.io { "Saved: " + pdfStatement(ctx, cur, txns, b).absolutePath } }) { Text("PDF") }
                        OutlinedButton({ editing = cur; dlg = "cust" }) { Text("Edit") }
                        OutlinedButton({ confirm = true }) { Text("Delete") }
                    } }
                    items(my, key = { it.id }) { t ->
                        val plus = t.type == "UDHAAR" || t.type == "REV_PAYMENT"
                        ItemRow("${fmtDate(t.date)}  ${t.type.replace("_", " ")}${if (t.reversed) " (reversed)" else ""}",
                            listOf(t.method, t.reference, t.note).filter { it.isNotBlank() }.joinToString(" | "),
                            (if (plus) "+" else "-") + money(t.amount), if (plus) Red else Emerald,
                            trailing = { if (!t.reversed && t.reversalOf == null) TextButton({ vm.go { vm.repo.reverse(t) } }) { Text("Reverse") } })
                    }
                }
                if (confirm) AlertDialog({ confirm = false }, title = { Text("Delete customer?") },
                    text = { Text("The customer is archived. All transaction history stays stored for audit.") },
                    confirmButton = { TextButton({ vm.go { vm.repo.archive(cur) }; confirm = false; open = null }) { Text("Archive") } },
                    dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
            } else when (tab) {
                0 -> HomeTab(sec.biz, customers, txns, sales, entries, pending, lastBackup) { dlg = it }
                1 -> CustomersTab(customers, txns, { open = it }) { editing = null; dlg = "cust" }
                2 -> LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Button({ dlg = "sale" }) { Text("Add Sale / \u092C\u093F\u0915\u094D\u0930\u0940 \u091C\u094B\u0921\u093C\u0947\u0902") } }
                    items(sales, key = { it.id }) { s ->
                        ItemRow(s.description, "${fmtDate(s.date)} | ${s.paymentType} | qty ${s.quantity}" + (customers.firstOrNull { it.id == s.customerId }?.let { " | ${it.name}" } ?: ""), money(s.total), Emerald)
                    }
                }
                3 -> {
                    var kind by remember { mutableStateOf("EXPENSE") }
                    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(kind == "EXPENSE", { kind = "EXPENSE" }, { Text("Expenses") }); FilterChip(kind == "INCOME", { kind = "INCOME" }, { Text("Income") })
                            Button({ dlg = if (kind == "EXPENSE") "exp" else "inc" }) { Text("Add") }
                        } }
                        items(entries.filter { it.kind == kind }, key = { it.id }) { e ->
                            ItemRow(e.category, "${fmtDate(e.date)} | ${e.method} | ${e.description}", money(e.amount), if (kind == "EXPENSE") Red else Emerald)
                        }
                    }
                }
                else -> MoreTab(customers, txns, sales, entries, pending, audits, lastBackup, vm, sec, locked) { lastBackup = it }
            }
        }
    }

    val textOf = { ex: List<String> -> ex.filter { it.isNotBlank() }.joinToString(" | ") }
    when (dlg) {
        "cust" -> CustomerDialog(editing, { dlg = "" }) { vm.go { vm.repo.saveCustomer(it) }; dlg = "" }
        "udhaar" -> EntryDialog("Add Udhaar / \u0909\u0927\u093E\u0930", customers, cur, extras = listOf("Description", "Notes"), onDismiss = { dlg = "" }) { c, a, _, ex, d ->
            vm.go { vm.repo.addTxn(Txn(customerId = c!!.id, type = "UDHAAR", amount = a, date = d, note = textOf(ex))) }; dlg = "" }
        "pay" -> EntryDialog("Receive Payment / \u092D\u0941\u0917\u0924\u093E\u0928", customers, cur, methods = listOf("Cash", "UPI", "Bank Transfer", "Other"),
            extras = listOf("Reference no. (optional)", "Notes"), onDismiss = { dlg = "" }) { c, a, m, ex, d ->
            vm.go { vm.repo.addTxn(Txn(customerId = c!!.id, type = "PAYMENT", amount = a, date = d, method = m, reference = ex[0], note = ex[1])) }; dlg = "" }
        "sale" -> EntryDialog("Add Sale / \u092C\u093F\u0915\u094D\u0930\u0940", customers, cur, custOptional = true, methods = listOf("Cash", "Credit"), amountLabel = "Unit price \u20B9",
            extras = listOf("Item / description", "Quantity (default 1)", "Discount \u20B9 (optional)", "Notes"), onDismiss = { dlg = "" }) { c, a, m, ex, d ->
            val qty = ex[1].toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
            val disc = parsePaise(ex[2]) ?: 0L
            val gross = BigDecimal(a).multiply(BigDecimal(qty)).setScale(0, RoundingMode.HALF_UP).toLong()
            val total = maxOf(0L, gross - disc)
            vm.go { vm.repo.addSale(Sale(customerId = c?.id, description = ex[0].ifBlank { "Sale" }, quantity = qty, unitPrice = a, discount = disc, total = total, paymentType = m, date = d, notes = ex[3])) }; dlg = "" }
        "exp", "inc" -> EntryDialog(if (dlg == "exp") "Add Expense / \u0916\u0930\u094D\u091A" else "Add Income / \u0906\u092F", null, methods = listOf("Cash", "UPI", "Bank", "Other"),
            extras = listOf("Category (Rent, Electricity, Transport, Salary, Purchase, Maintenance, Other or custom)", "Description", "Notes"), onDismiss = { dlg = "" }) { _, a, m, ex, d ->
            vm.go { vm.repo.addEntry(MoneyEntry(kind = if (dlg == "exp") "EXPENSE" else "INCOME", category = ex[0].ifBlank { "Other" }, amount = a, date = d, description = ex[1], method = m, notes = ex[2])) }; dlg = "" }
    }
}

@Composable fun HomeTab(biz: String, cs: List<Customer>, ts: List<Txn>, sales: List<Sale>, es: List<MoneyEntry>, pending: Int, lastBackup: Long, act: (String) -> Unit) {
    val t = dayStart(); val td = summarize(t, t + DAY, sales, ts, es); val ms = summarize(monthStart(), Long.MAX_VALUE, sales, ts, es)
    val out = cs.sumOf { maxOf(0L, bal(it, ts)) }; val names = cs.associate { it.id to it.name }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(biz, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        item { StatRow(st("Today's Sales", money(td.sales)), st("Today's Collections", money(td.collections), Emerald)) }
        item { StatRow(st("Total Outstanding", money(out), Red), st("Total Customers", cs.size.toString())) }
        item { StatRow(st("Today's Expenses", money(td.expenses), Red), st("Total Income", money(es.filter { it.kind == "INCOME" }.sumOf { it.amount }))) }
        item { StatRow(st("Monthly Sales", money(ms.sales)), st("Monthly Expenses", money(ms.expenses), Red)) }
        item { StatRow(st("Pending Sync", pending.toString()), st("Last Backup", if (lastBackup == 0L) "Never" else fmtDate(lastBackup))) }
        item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ act("cust") }) { Text("Customer") }; Button({ act("udhaar") }) { Text("Udhaar") }; Button({ act("pay") }) { Text("Receive") }
            Button({ act("sale") }) { Text("Sale") }; Button({ act("exp") }) { Text("Expense") }
        } }
        item { Text("Recent transactions", fontWeight = FontWeight.Bold) }
        items(ts.take(8), key = { it.id }) { x ->
            val plus = x.type == "UDHAAR" || x.type == "REV_PAYMENT"
            ItemRow(names[x.customerId] ?: "-", "${fmtDate(x.date)} | ${x.type.replace("_", " ")}", money(x.amount), if (plus) Red else Emerald)
        }
    }
}

@Composable fun CustomersTab(cs: List<Customer>, ts: List<Txn>, open: (String) -> Unit, add: () -> Unit) {
    var q by remember { mutableStateOf("") }; var sort by remember { mutableStateOf("name") }; var filter by remember { mutableStateOf("all") }
    val list = cs.filter { (it.name + it.mobile).contains(q, true) }.filter {
        val b = bal(it, ts); filter == "all" || (filter == "due" && b > 0) || (filter == "adv" && b < 0)
    }.let { l -> if (sort == "name") l.sortedBy { it.name.lowercase() } else l.sortedByDescending { bal(it, ts) } }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { OutlinedTextField(q, { q = it }, label = { Text("Search / \u0916\u094B\u091C\u0947\u0902") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(filter == "all", { filter = "all" }, { Text("All") }); FilterChip(filter == "due", { filter = "due" }, { Text("Due") }); FilterChip(filter == "adv", { filter = "adv" }, { Text("Advance") })
            FilterChip(sort == "name", { sort = "name" }, { Text("Sort: name") }); FilterChip(sort == "bal", { sort = "bal" }, { Text("Sort: balance") })
        } }
        item { Button(add) { Text("Add Customer / \u0917\u094D\u0930\u093E\u0939\u0915 \u091C\u094B\u0921\u093C\u0947\u0902") } }
        items(list, key = { it.id }) { c -> val b = bal(c, ts); ItemRow(c.name, c.mobile, money(b), if (b > 0) Red else Emerald, { open(c.id) }) }
    }
}

@Composable fun MoreTab(cs: List<Customer>, ts: List<Txn>, sales: List<Sale>, es: List<MoneyEntry>, pending: Int, audits: Int, lastBackup: Long,
                        vm: MainVm, sec: Sec, locked: MutableState<Boolean>, setBackup: (Long) -> Unit) {
    val ctx = LocalContext.current; var p by remember { mutableStateOf(1) }
    val t = dayStart()
    val s = when (p) { 0 -> summarize(t, t + DAY, sales, ts, es); 1 -> summarize(t - 6 * DAY, t + DAY, sales, ts, es); 2 -> summarize(monthStart(), Long.MAX_VALUE, sales, ts, es); else -> summarize(0, Long.MAX_VALUE, sales, ts, es) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Reports / \u0930\u093F\u092A\u094B\u0930\u094D\u091F", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Today", "7 days", "This month", "All").forEachIndexed { i, l -> FilterChip(p == i, { p = i }, { Text(l) }) }
        }
        StatRow(st("Sales (cash+credit)", money(s.sales)), st("Collections", money(s.collections), Emerald))
        StatRow(st("Cash sales", money(s.cashSales)), st("Credit sales", money(s.creditSales)))
        StatRow(st("Expenses", money(s.expenses), Red), st("Other income", money(s.income)))
        StatRow(st("Estimated profit", money(s.profit), if (s.profit < 0) Red else Emerald), st("Outstanding now", money(cs.sumOf { maxOf(0L, bal(it, ts)) }), Red))
        Text("Collections are payments on old credit and are NOT counted again as income. Estimated profit = sales - expenses + other income (no stock cost).", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Button({ vm.io { "Saved: " + csvAll(ctx, cs, ts, sales, es).absolutePath } }, Modifier.fillMaxWidth()) { Text("Export CSV (Excel compatible)") }
        Button({ vm.io { val f = backupDb(ctx, vm.repo.db); sec.lastBackup = now(); setBackup(now()); "Backup saved: " + f.absolutePath } }, Modifier.fillMaxWidth()) { Text("Local Backup") }
        OutlinedButton({ locked.value = true }, Modifier.fillMaxWidth()) { Text("Lock now") }
        Text("Pending sync: $pending (cloud sync not configured; app works fully offline)")
        Text("Audit log entries: $audits")
        Text("BHULLI KA KHTA v1.0.0  |  ${sec.biz}  |  Currency INR (\u20B9)", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable fun CustomerDialog(c: Customer?, onDismiss: () -> Unit, onSave: (Customer) -> Unit) {
    var n by remember { mutableStateOf(c?.name ?: "") }; var m by remember { mutableStateOf(c?.mobile ?: "") }; var a by remember { mutableStateOf(c?.address ?: "") }
    var o by remember { mutableStateOf(if (c == null) "0" else (c.openingBalance / 100.0).toString()) }; var nt by remember { mutableStateOf(c?.notes ?: "") }
    var err by remember { mutableStateOf("") }
    AlertDialog(onDismiss, title = { Text(if (c == null) "Add Customer" else "Edit Customer") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(n, { n = it }, label = { Text("Name / \u0928\u093E\u092E") }, singleLine = true)
            OutlinedTextField(m, { m = it }, label = { Text("Mobile") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            OutlinedTextField(a, { a = it }, label = { Text("Address") })
            OutlinedTextField(o, { o = it }, label = { Text("Opening balance \u20B9 (negative = advance)") }, singleLine = true)
            OutlinedTextField(nt, { nt = it }, label = { Text("Notes") })
            if (err.isNotEmpty()) Text(err, color = Red)
        } }, confirmButton = { Button({
            val ob = parsePaise(o)
            if (n.isBlank()) err = "Enter name" else if (ob == null) err = "Invalid opening balance"
            else onSave((c ?: Customer(name = n)).copy(name = n.trim(), mobile = m.trim(), address = a.trim(), openingBalance = ob, notes = nt))
        }) { Text("Save") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable fun EntryDialog(title: String, customers: List<Customer>?, pre: Customer? = null, custOptional: Boolean = false, methods: List<String>? = null,
                            amountLabel: String = "Amount \u20B9 / \u0930\u0915\u092E", extras: List<String> = emptyList(), onDismiss: () -> Unit,
                            onSave: (Customer?, Long, String, List<String>, Long) -> Unit) {
    var cust by remember { mutableStateOf(pre) }; var amt by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(methods?.firstOrNull() ?: "") }; var date by remember { mutableStateOf(fmtDate(now())) }
    val ex = remember { mutableStateListOf<String>().apply { repeat(extras.size) { add("") } } }
    var err by remember { mutableStateOf("") }; var menu by remember { mutableStateOf(false) }
    AlertDialog(onDismiss, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (customers != null) Box {
                OutlinedButton({ menu = true }) { Text(cust?.name ?: "Select customer / \u0917\u094D\u0930\u093E\u0939\u0915 \u091A\u0941\u0928\u0947\u0902") }
                DropdownMenu(menu, { menu = false }) { customers.forEach { c -> DropdownMenuItem(text = { Text(c.name) }, onClick = { cust = c; menu = false }) } }
            }
            OutlinedTextField(amt, { amt = it }, label = { Text(amountLabel) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            methods?.let { ms -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) { ms.forEach { m -> FilterChip(method == m, { method = m }, { Text(m, maxLines = 1) }) } } }
            OutlinedTextField(date, { date = it }, label = { Text("Date dd-MM-yyyy") }, singleLine = true)
            extras.forEachIndexed { i, l -> OutlinedTextField(ex[i], { ex[i] = it }, label = { Text(l) }) }
            if (err.isNotEmpty()) Text(err, color = Red)
        } }, confirmButton = { Button({
            val a = parsePaise(amt); val d = parseDate(date)
            val need = customers != null && (!custOptional || method == "Credit")
            when {
                a == null || a <= 0 -> err = "Enter a valid amount"
                d == null -> err = "Invalid date (dd-MM-yyyy)"
                need && cust == null -> err = "Select a customer"
                else -> onSave(cust, a, method, ex.toList(), d)
            }
        }) { Text("Save") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
