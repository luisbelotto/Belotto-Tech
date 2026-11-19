package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Client
import com.example.ui.theme.BackgroundLight
import com.example.ui.theme.BelottoBluePrimary
import com.example.ui.theme.BelottoCyanLight
import java.text.NumberFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClientsScreen(
    clients: List<Client>,
    onSaveClient: (Client) -> Unit,
    onDeleteClient: (Long) -> Unit
) {
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    var searchQuery by remember { mutableStateOf("") }
    var showDialog by remember { mutableStateOf(false) }
    var editingClient by remember { mutableStateOf<Client?>(null) }

    val filtered = clients.filter {
        it.name.contains(searchQuery, ignoreCase = true) ||
                it.document.contains(searchQuery, ignoreCase = true) ||
                it.phone.contains(searchQuery, ignoreCase = true) ||
                it.branches.any { b -> b.contains(searchQuery, ignoreCase = true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Clientes", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = BelottoBluePrimary
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingClient = null
                    showDialog = true
                },
                containerColor = BelottoBluePrimary,
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = "Adicionar Cliente")
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(BackgroundLight)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Buscar clientes por nome, CNPJ, telefone, filial...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White
                )
            )

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.id }) { client ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                editingClient = client
                                showDialog = true
                            },
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(client.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF1E293B))
                                if (client.customHourlyRate != null) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = BelottoCyanLight
                                    ) {
                                        Text(
                                            "${currencyFormat.format(client.customHourlyRate)}/h",
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = BelottoBluePrimary
                                        )
                                    }
                                }
                            }

                            if (client.document.isNotBlank()) {
                                Text("CNPJ/CPF: ${client.document}", fontSize = 12.sp, color = Color(0xFF64748B))
                            }
                            if (client.phone.isNotBlank() || client.email.isNotBlank()) {
                                Text(
                                    listOf(client.phone, client.email).filter { it.isNotBlank() }.joinToString(" • "),
                                    fontSize = 12.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                            if (client.address.isNotBlank()) {
                                Text("Endereço: ${client.address}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                            if (client.branches.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFF0F9FF),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBAE6FD))
                                ) {
                                    Text(
                                        text = "Lojas / Filiais (${client.branches.size}): ${client.branches.joinToString(" • ")}",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = BelottoBluePrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        ClientDialog(
            client = editingClient,
            onDismiss = { showDialog = false },
            onSave = { saved ->
                onSaveClient(saved)
                showDialog = false
            },
            onDelete = { id ->
                onDeleteClient(id)
                showDialog = false
            }
        )
    }
}

@Composable
private fun ClientDialog(
    client: Client?,
    onDismiss: () -> Unit,
    onSave: (Client) -> Unit,
    onDelete: (Long) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var name by remember { mutableStateOf(client?.name ?: "") }
    var document by remember { mutableStateOf(client?.document ?: "") }
    var phone by remember { mutableStateOf(client?.phone ?: "") }
    var email by remember { mutableStateOf(client?.email ?: "") }
    var address by remember { mutableStateOf(client?.address ?: "") }
    var branches by remember { mutableStateOf(client?.branches ?: emptyList()) }
    var newBranchInput by remember { mutableStateOf("") }
    var customRate by remember { mutableStateOf(client?.customHourlyRate?.toString() ?: "") }
    var notes by remember { mutableStateOf(client?.notes ?: "") }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = {
            focusManager.clearFocus()
            onDismiss()
        },
        title = { Text(if (client == null) "Novo Cliente" else "Editar Cliente") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome / Razão Social *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_client_name")
                )
                OutlinedTextField(
                    value = document,
                    onValueChange = { document = it },
                    label = { Text("CNPJ ou CPF") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Telefone / WhatsApp") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("E-mail") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Endereço Completo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customRate,
                    onValueChange = { customRate = it },
                    label = { Text("Valor/Hora Personalizado (R$)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color(0xFFE2E8F0))

                Text(
                    text = "Lojas / Filiais (${branches.size})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = BelottoBluePrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newBranchInput,
                        onValueChange = { newBranchInput = it },
                        label = { Text("Nova Loja ou Filial") },
                        placeholder = { Text("Ex: Loja 01 - Centro") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_new_branch")
                    )
                    FilledTonalIconButton(
                        onClick = {
                            val trimmed = newBranchInput.trim()
                            if (trimmed.isNotBlank() && branches.none { it.equals(trimmed, ignoreCase = true) }) {
                                branches = branches + trimmed
                                newBranchInput = ""
                            }
                        },
                        enabled = newBranchInput.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("button_add_branch")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Adicionar loja ou filial")
                    }
                }

                if (branches.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        branches.forEachIndexed { idx, branchName ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFF0F9FF),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBAE6FD)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = branchName,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFF0F172A),
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            branches = branches.filterIndexed { i, _ -> i != idx }
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remover loja ou filial",
                                            tint = Color(0xFF64748B),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        focusManager.clearFocus()
                        val pendingBranch = newBranchInput.trim()
                        val finalBranches = if (pendingBranch.isNotBlank() && branches.none { it.equals(pendingBranch, ignoreCase = true) }) {
                            branches + pendingBranch
                        } else {
                            branches
                        }
                        val toSave = Client(
                            id = client?.id ?: 0L,
                            name = name.trim(),
                            document = document.trim(),
                            phone = phone.trim(),
                            email = email.trim(),
                            address = address.trim(),
                            branches = finalBranches,
                            customHourlyRate = customRate.toDoubleOrNull(),
                            notes = notes.trim(),
                            createdAt = client?.createdAt ?: System.currentTimeMillis()
                        )
                        onSave(toSave)
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("button_save_client")
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            Row {
                if (client != null) {
                    TextButton(
                        onClick = { showDeleteConfirmDialog = true },
                        modifier = Modifier.testTag("button_delete_client")
                    ) {
                        Text("Excluir", color = Color(0xFFEF4444))
                    }
                }
                TextButton(
                    onClick = {
                        focusManager.clearFocus()
                        onDismiss()
                    }
                ) {
                    Text("Cancelar")
                }
            }
        }
    )

    if (showDeleteConfirmDialog && client != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Apagar Cliente?", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    "Tem certeza que deseja apagar o cliente \"${client.name}\"? Todos os dados cadastrados deste cliente (incluindo lojas/filiais vinculadas) serão excluídos permanentemente."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        showDeleteConfirmDialog = false
                        onDelete(client.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.testTag("button_confirm_delete_client")
                ) {
                    Text("Sim, Apagar")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDeleteConfirmDialog = false },
                    modifier = Modifier.testTag("button_cancel_delete_client")
                ) {
                    Text("Cancelar")
                }
            }
        )
    }
}
