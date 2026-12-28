"use client";

import { useEffect, useState } from "react";
import { apiClient, ApiException } from "@/lib/apiClient";
import type { Page, SellerProfileResponse, SellerStatus } from "@/lib/types";
import {
  Button,
  Card,
  EmptyState,
  ErrorState,
  LoadingState,
  PageHeader,
  Pagination,
  StatusBadge,
  Table,
  formatDate,
} from "@/components/ui";

const STATUS_FILTERS: { value: SellerStatus; label: string }[] = [
  { value: "PENDING", label: "En attente" },
  { value: "APPROVED", label: "Approuvés" },
  { value: "REJECTED", label: "Rejetés" },
  { value: null, label: "Tous" },
];

export default function SellersPage() {
  const [status, setStatus] = useState<SellerStatus>("PENDING");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<Page<SellerProfileResponse> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [actingId, setActingId] = useState<string | null>(null);

  /** Correction de catégorie par l'administrateur : effective au 1er du mois suivant, avec motif et historique. */
  async function correctCategory(s: SellerProfileResponse) {
    const target = s.feeCategory === "HIGH_PRICE" ? "STANDARD" : "HIGH_PRICE";
    const label = target === "HIGH_PRICE" ? "Prix élevés (2 000 FCFA/mois)" : "Standard (500 FCFA/mois)";
    const notes = prompt(`Passer ${s.shopName} en catégorie ${label} au 1er du mois suivant.
Motif de la correction :`);
    if (!notes || !notes.trim()) return;
    setActingId(s.id);
    try {
      await apiClient.post("/api/admin/seller-fees/category-corrections", { sellerProfileId: s.id, category: target, notes: notes.trim() });
      alert("Correction enregistrée : elle prendra effet au 1er du mois suivant.");
    } catch (e) {
      alert(e instanceof ApiException ? e.message : "Erreur lors de la correction.");
    } finally {
      setActingId(null);
    }
  }

  function load() {
    setLoading(true);
    setError(null);
    apiClient
      .get<Page<SellerProfileResponse>>("/api/sellers/admin", { status: status ?? undefined, page, size: 20 })
      .then(setData)
      .catch((e) => setError(e instanceof ApiException ? e.message : "Erreur de chargement."))
      .finally(() => setLoading(false));
  }

  useEffect(load, [status, page]);

  async function decide(id: string, newStatus: "APPROVED" | "REJECTED") {
    setActingId(id);
    try {
      await apiClient.patch(`/api/sellers/admin/${id}/status`, { status: newStatus, adminNote: null });
      load();
    } catch (e) {
      alert(e instanceof ApiException ? e.message : "Erreur lors de la décision.");
    } finally {
      setActingId(null);
    }
  }

  return (
    <div>
      <PageHeader title="Candidatures vendeurs" subtitle="Approuver ou rejeter une demande d'ouverture de boutique" />

      <div className="mb-4 flex gap-2">
        {STATUS_FILTERS.map((f) => (
          <button
            key={f.label}
            onClick={() => {
              setStatus(f.value);
              setPage(0);
            }}
            className={`rounded-full px-3 py-1.5 text-sm font-medium transition ${
              status === f.value ? "bg-primary text-white" : "bg-surface text-muted ring-1 ring-border"
            }`}
          >
            {f.label}
          </button>
        ))}
      </div>

      {loading && <LoadingState />}
      {error && <ErrorState message={error} />}

      {data && (
        <Card>
          {data.content.length === 0 ? (
            <EmptyState message="Aucune candidature." />
          ) : (
            <Table headers={["Boutique", "Candidat", "Catégorie", "Statut", "Demandé le", "Actions"]}>
              {data.content.map((s) => (
                <tr key={s.id}>
                  <td className="px-4 py-3 font-medium text-foreground">{s.shopName}</td>
                  <td className="px-4 py-3">
                    <div>{s.userFullName}</div>
                    <div className="text-xs text-muted">{s.userPhoneNumber}</div>
                  </td>
                  <td className="px-4 py-3 text-muted">{s.feeCategory === "HIGH_PRICE" ? "Prix élevés" : "Standard"}</td>
                  <td className="px-4 py-3">
                    <StatusBadge status={s.status} />
                  </td>
                  <td className="px-4 py-3 text-muted">{formatDate(s.createdAt)}</td>
                  <td className="px-4 py-3">
                    {s.status === "PENDING" && (
                      <div className="flex gap-2">
                        <Button
                          onClick={() => decide(s.id, "APPROVED")}
                          disabled={actingId === s.id}
                        >
                          Approuver
                        </Button>
                        <Button
                          variant="danger"
                          onClick={() => decide(s.id, "REJECTED")}
                          disabled={actingId === s.id}
                        >
                          Rejeter
                        </Button>
                      </div>
                    )}
                    {s.status === "APPROVED" && (
                      <Button variant="secondary" onClick={() => correctCategory(s)} disabled={actingId === s.id}>
                        Corriger la catégorie
                      </Button>
                    )}
                  </td>
                </tr>
              ))}
            </Table>
          )}
        </Card>
      )}
      {data && <Pagination page={data.number} totalPages={data.totalPages} onChange={setPage} />}
    </div>
  );
}
