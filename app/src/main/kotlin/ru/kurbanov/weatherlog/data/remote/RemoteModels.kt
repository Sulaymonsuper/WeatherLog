package ru.kurbanov.weatherlog.data.remote

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

/** Объект хранилища бэкенда. Наше наблюдение лежит в [payload] как произвольный JSON. */
data class StorageObject(
    @SerializedName("id") val id: String, // UUID, генерирует клиент
    @SerializedName("payload") val payload: JsonElement,
    @SerializedName("created_at") val createdAt: Long, // Unix-время, секунды
    @SerializedName("changed_at") val changedAt: Long,
    @SerializedName("last_updated_by") val lastUpdatedBy: String, // id устройства
)

data class ObjectsResponse(
    @SerializedName("objects") val objects: List<StorageObject>,
    @SerializedName("revision") val revision: Long,
)

data class ObjectResponse(
    @SerializedName("object") val item: StorageObject,
    @SerializedName("revision") val revision: Long,
)

data class PatchRequest(
    @SerializedName("objects") val objects: List<StorageObject>,
)

/** action: "added" | "updated" | "removed" | "kept"; [item] == null для «kept» удалённого объекта. */
data class PatchResultItem(
    @SerializedName("id") val id: String,
    @SerializedName("action") val action: String,
    @SerializedName("object") val item: StorageObject?,
)

data class PatchResponse(
    @SerializedName("results") val results: List<PatchResultItem>,
    @SerializedName("revision") val revision: Long,
)
