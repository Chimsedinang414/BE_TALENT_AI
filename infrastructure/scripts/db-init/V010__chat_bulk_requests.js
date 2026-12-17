// V010: run after V009. Delivery writes use a transaction per recipient.
(() => {
  const chat = typeof dbChat === "undefined" ? db.getSiblingDB("searchjob_chat") : dbChat;
  if (chat.getName() !== "searchjob_chat") throw Error("Wrong database");
  const hello = chat.runCommand({ hello: 1 });
  const tables = chat.getCollectionNames();
  function unique(collection, fields) {
    return collection.getIndexes().some(i => i.unique && Object.keys(i.key).join(",") === fields);
  }
  const ready = {
    transactions: Boolean(hello.setName || hello.msg === "isdbgrid"),
    uniqueConversation: unique(chat.conversations, "companyId,candidateId"),
    uniqueMessage: unique(chat.messages, "convId,senderId,clientMsgId"),
    existingRequests: tables.includes("chat_bulk_requests")
  };
  printjson(ready);
  if (!ready.uniqueConversation || !ready.uniqueMessage) {
    throw Error("Apply V007/V009 on a replica set or sharded cluster before enabling bulk chat");
  }
  // Standalone local installations can still initialize all services and use ordinary messaging.
  if (!ready.transactions) print("Bulk chat requires replica set support before accepting requests");
  if (typeof dryRun !== "undefined" && dryRun) return;
  if (!ready.existingRequests) {
    chat.createCollection("chat_bulk_requests", { validator: { $jsonSchema: {
      bsonType: "object",
      required: ["_id", "fingerprint", "owner", "leaseUntil", "expireAt"],
      properties: {
        _id: { bsonType: "string" },
        fingerprint: { bsonType: "string", pattern: "^[0-9a-f]{64}$" },
        owner: { bsonType: "string" },
        leaseUntil: { bsonType: "date" },
        expireAt: { bsonType: "date" },
        result: { bsonType: ["object", "null"] }
      }
    } } });
  }
  chat.chat_bulk_requests.createIndex({ expireAt: 1 }, { expireAfterSeconds: 0, name: "bulk_request_ttl_idx" });
  printjson({ indexes: chat.chat_bulk_requests.getIndexes().map(i => i.name),
    requests: chat.chat_bulk_requests.countDocuments(), conversations: chat.conversations.countDocuments(),
    messages: chat.messages.countDocuments() });
})();
