# Deploy Oracle — API de casamento

## Onde fica o quê

| Parte | Onde |
|-------|------|
| Front (landing, convite, admin) | Cloudflare Pages `loven` |
| API Spring Boot | Oracle VM → `https://api.somosloven.com.br` |
| Banco | Neon (mesmo da Render) |
| Surpresas digitais | **fora** da Oracle (não sobe mais nesta VM) |

## Deploy da API

```bash
cd site-casamento-backend
./scripts/deploy-api-oracle.sh
```

Compila no Mac, envia o jar, recria `loven-api` + Caddy. **Não** rode Maven na VM.

## `.env` na VM (`~/loven-api/.env`)

Obrigatório: `DB_*`, `JWT_SECRET`, `ADMIN_*`, `CLOUDINARY_*`.  
Opcional: Asaas/Mercado Pago (assinatura e presentes no cartão).

Webhooks devem apontar para:

- Asaas: `https://api.somosloven.com.br/api/webhooks/asaas`
- Mercado Pago: `https://api.somosloven.com.br/api/webhooks/mercadopago`
- OAuth MP: `https://api.somosloven.com.br/api/admin/mercadopago/oauth/callback`

## Render

Depois de validar health + RSVP + checkout, **suspende** o serviço `site-casamento-backend-nrfb` na Render.
