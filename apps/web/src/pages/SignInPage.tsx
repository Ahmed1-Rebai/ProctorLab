import { Logo } from '@proctorlab/ui/brand/Logo'
import { Button } from '@proctorlab/ui/components/button'
import { Card, CardContent } from '@proctorlab/ui/components/card'

export function SignInPage({ error, onSignIn }: { error?: Error; onSignIn: () => void }) {
  return (
    <div className="grid min-h-svh place-items-center bg-background p-4">
      <Card className="w-full max-w-sm">
        <CardContent className="flex flex-col items-center gap-6 py-6 text-center">
          <Logo stacked className="h-44" />
          <div className="space-y-1">
            <h1 className="text-xl font-semibold">Sign in to ProctorLab</h1>
            <p className="text-sm text-muted-foreground">Use your institution account.</p>
          </div>
          {error && <p className="text-sm text-destructive">{error.message}</p>}
          <Button size="lg" className="w-full" onClick={onSignIn}>
            {error ? 'Try again' : 'Sign in'}
          </Button>
        </CardContent>
      </Card>
    </div>
  )
}
