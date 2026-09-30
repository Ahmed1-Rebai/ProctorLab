import { ArrowRightIcon } from 'lucide-react'
import { Link } from 'react-router'
import { useMe } from '@/api/queries'
import { isStaff } from '@/app/roles'
import { MyExams } from '@/components/attempt/MyExams'
import { ProblemMessage } from '@/components/ProblemMessage'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'

export function HomePage() {
  const { data: me, error, isPending } = useMe()
  if (isPending) return <Skeleton className="h-40 w-full" />
  if (error) return <ProblemMessage error={error} />

  return (
    <div className="space-y-8">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">Welcome, {me.name ?? me.username}</h1>
        <p className="text-muted-foreground">{me.institution}</p>
      </div>
      {isStaff(me) && (
        <Card>
          <CardHeader>
            <CardTitle>Prepare an exam</CardTitle>
            <CardDescription>Write the questions, then schedule sessions and invite candidates.</CardDescription>
          </CardHeader>
          <CardContent>
            <Button asChild>
              <Link to="/exams">Go to exams <ArrowRightIcon /></Link>
            </Button>
          </CardContent>
        </Card>
      )}
      <section className="space-y-4">
        <h2 className="text-lg font-semibold">My exams</h2>
        <MyExams />
      </section>
    </div>
  )
}
