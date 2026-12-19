package ua.svitlo.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class AddressStep(val label: String) {
    Place("AddressPlace"), Street("AddressStreet"), House("AddressHouse"), Group("Group")
}

@Composable internal fun AddressDialog(
    region: String,
    l: Strings,
    client: AddressClient,
    onDismiss: () -> Unit,
    onGroup: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(AddressStep.Place) }
    var place by remember { mutableStateOf<AddressItem?>(null) }
    var street by remember { mutableStateOf<AddressItem?>(null) }
    var house by remember { mutableStateOf<AddressItem?>(null) }
    var query by remember { mutableStateOf("") }
    var choices by remember { mutableStateOf<List<AddressItem>>(emptyList()) }
    var groups by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    val search = {
        if (!busy && query.isNotBlank() && step != AddressStep.Group) {
            busy = true
            status = null
            choices = emptyList()
            scope.launch {
                try {
                    choices = when (step) {
                        AddressStep.Place -> client.places(region,query)
                        AddressStep.Street -> client.streets(region,requireNotNull(place).id,query)
                        AddressStep.House -> client.houses(region,requireNotNull(street).id,query)
                        AddressStep.Group -> emptyList()
                    }
                    if (choices.isEmpty()) status = "AddressNoResults"
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    status = "AddressUnavailable"
                } finally {
                    busy = false
                }
            }
        }
        Unit
    }

    fun choose(item: AddressItem) {
        if (busy) return
        query = ""
        choices = emptyList()
        status = null
        when (step) {
            AddressStep.Place -> { place = item; step = AddressStep.Street }
            AddressStep.Street -> { street = item; step = AddressStep.House }
            AddressStep.House -> {
                house = item
                step = AddressStep.Group
                groups = emptyList()
                busy = true
                scope.launch {
                    try {
                        groups = client.groups(region,requireNotNull(street).id,item.id)
                        if (groups.isEmpty()) status = "AddressNoGroup"
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        status = "AddressUnavailable"
                    } finally {
                        busy = false
                    }
                }
            }
            AddressStep.Group -> Unit
        }
    }

    fun back() {
        if (busy) return
        query = ""
        choices = emptyList()
        groups = emptyList()
        status = null
        when (step) {
            AddressStep.Place -> onDismiss()
            AddressStep.Street -> { place = null; step = AddressStep.Place }
            AddressStep.House -> { street = null; step = AddressStep.Street }
            AddressStep.Group -> { house = null; step = AddressStep.House }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(l("AddressSearch")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(l("AddressPrivacy"),style=MaterialTheme.typography.bodySmall)
                val selected = listOfNotNull(place?.label,street?.label,house?.label)
                if (selected.isNotEmpty()) Text(selected.joinToString(" · "))
                if (step != AddressStep.Group) {
                    OutlinedTextField(
                        value=query,
                        onValueChange={ query=it.take(120); choices=emptyList(); status=null },
                        enabled=!busy, singleLine=true, label={Text(l(step.label))},
                        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                        keyboardActions=KeyboardActions(onSearch={ search() })
                    )
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                status?.let { Text(l(it)) }
                if (groups.size > 1) Text(l("AddressMultiple"))
                if (choices.isNotEmpty() || groups.isNotEmpty()) {
                    LazyColumn(Modifier.heightIn(max=230.dp)) {
                        items(choices,key={it.id}) { item ->
                            TextButton(onClick={choose(item)}){Text(item.label)}
                        }
                        items(groups,key={it}) { group ->
                            TextButton(onClick={onGroup(group)}){Text(l("AddressUseGroup",group))}
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (step != AddressStep.Group) {
                TextButton(enabled=!busy && query.isNotBlank(),onClick=search){Text(l("AddressFind"))}
            }
        },
        dismissButton = {
            TextButton(enabled=!busy,onClick={back()}){Text(l("Back"))}
        }
    )
}
